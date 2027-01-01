"""tools/gate_sync.py against synthetic strings in a temporary workspace only."""

import contextlib
import io
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import gate_sync  # noqa: E402


CANONICAL = 'function aibiGate(s) {\n  return "new";\n}\n'
OLD_HASH = gate_sync.digest_of('function aibiGate(s) {\n  return "old";\n}')


def source(value="old", eol="\n", tail=True, call="aibiGate({});"):
    lines = [
        'let gate = """',
        "    // AIBI_GATE_BEGIN",
        "    function aibiGate(s) {",
        f'      return "{value}";',
        "    }",
        "    // AIBI_GATE_END",
        '    """',
        call,
    ]
    return (eol.join(lines) + (eol if tail else "")).encode()


class GateSyncTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.workspace = Path(temporary.name).resolve()
        self.project = self.workspace / "AIBI"
        canonical = self.project / gate_sync.CANONICAL
        canonical.parent.mkdir(parents=True)
        canonical.write_text(CANONICAL)
        self.files = []
        for repo, relative in gate_sync.TARGETS:
            path = self.workspace / (repo or "AIBI") / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(source(call=self.call_for(repo, relative)))
            self.files.append(path)

    @staticmethod
    def call_for(repo, relative):
        if (repo, relative) == gate_sync.QA_TEST:
            return 'context.objectForKeyedSubscript("aibiGate")'
        return "aibiGate({});"

    def run_sync(self, *argv, project=None):
        output = io.StringIO()
        with contextlib.redirect_stdout(output), contextlib.redirect_stderr(output):
            return gate_sync.main(list(argv), project or self.project)

    def apply(self):
        return self.run_sync("--apply", "--from-sha256", OLD_HASH)

    def snapshot(self):
        return {path: path.read_bytes() for path in self.files if path.is_file()}

    def assert_refused(self):
        before = self.snapshot()
        self.assertNotEqual(self.run_sync(), 0)
        self.assertNotEqual(self.apply(), 0)
        self.assertEqual(self.snapshot(), before)
        self.assertEqual(list(self.workspace.rglob(".gate-sync-*")), [])

    def test_round_trip_keeps_bytes_and_modes_then_is_current(self):
        crlf, untailed = self.files[0], self.files[1]
        crlf.write_bytes(source(eol="\r\n"))
        untailed.write_bytes(source(tail=False))
        crlf.chmod(0o640)
        modes = [path.stat().st_mode for path in self.files]

        self.assertEqual(self.run_sync("--check"), 1)
        self.assertEqual(self.apply(), 0)

        self.assertEqual(crlf.read_bytes(), source("new", eol="\r\n"))
        self.assertEqual(untailed.read_bytes(), source("new", tail=False))
        for (repo, relative), path in zip(gate_sync.TARGETS[2:], self.files[2:]):
            self.assertEqual(path.read_bytes(), source("new", call=self.call_for(repo, relative)))
        self.assertEqual([path.stat().st_mode for path in self.files], modes)
        inodes = [path.stat().st_ino for path in self.files]
        self.assertEqual(self.run_sync(), 0)
        self.assertEqual(self.apply(), 0)
        self.assertEqual([path.stat().st_ino for path in self.files], inodes)

    def test_one_bad_target_blocks_every_write(self):
        cases = {
            "unknown old hash": source("local edit"),
            "no markers": b"aibiGate({});\n",
            "duplicate marker": source() + b"// AIBI_GATE_END\n",
            "joined END marker": source().replace(b'AIBI_GATE_END\n    """', b'AIBI_GATE_END    """'),
            "duplicate function": source() + b"function aibiGate(s) {}\n",
            "no call": source(call=""),
            "commented call": source(call="// aibiGate({});"),
        }
        last_required = self.files[-2]
        for name, data in cases.items():
            with self.subTest(name):
                last_required.write_bytes(data)
                self.assert_refused()
        last_required.unlink()
        self.assert_refused()

    def test_current_tree_fails_on_any_defect_except_absent_qa_copy(self):
        self.assertEqual(self.apply(), 0)
        self.files[-1].unlink()
        self.assertEqual(self.run_sync(), 0)
        for name, data in {
            "no markers": b"aibiGate({});\n",
            "duplicate marker": source("new") + b"// AIBI_GATE_BEGIN\n",
            "nonmatching function": source("different"),
            "duplicate function": source("new") + b"function aibiGate(s) {}\n",
            "no call": source("new", call=""),
        }.items():
            with self.subTest(name):
                self.files[0].write_bytes(data)
                self.assertEqual(self.run_sync(), 1)
        self.files[0].unlink()
        self.assertEqual(self.run_sync(), 1)

    def test_symlinks_are_refused(self):
        outside = self.workspace / "outside"
        outside.mkdir()

        def check_alias(path, destination):
            path.rename(destination)
            path.symlink_to(destination)
            self.assert_refused()
            path.unlink()
            destination.rename(path)

        check_alias(self.files[-2], outside / "file")
        check_alias(self.files[0], self.project / "alias-inside-project")
        check_alias(self.files[-2].parent, outside / "directory")
        check_alias(self.workspace / "HanTool", outside / "sibling")
        check_alias(self.project / gate_sync.CANONICAL, outside / "canonical")

        alias = outside / "AIBI"
        alias.symlink_to(self.project)
        self.assertEqual(self.run_sync(project=alias), 2)

        os.link(self.files[0], outside / "hardlink")
        self.assert_refused()

    def test_change_after_preflight_is_not_overwritten(self):
        before = self.snapshot()
        edited = source("concurrent")
        real_fsync = os.fsync

        def fsync(descriptor):
            self.files[0].write_bytes(edited)
            real_fsync(descriptor)

        with mock.patch.object(gate_sync.os, "fsync", fsync):
            self.assertEqual(self.apply(), 1)
        self.assertEqual(self.snapshot(), {**before, self.files[0]: edited})
        self.assertEqual(list(self.workspace.rglob(".gate-sync-*")), [])

    def test_apply_requires_a_well_formed_old_hash(self):
        before = self.snapshot()
        for argv in (["--apply"], ["--apply", "--from-sha256", "abc"], ["--from-sha256", OLD_HASH]):
            with self.subTest(argv=argv), self.assertRaises(SystemExit) as raised:
                self.run_sync(*argv)
            self.assertNotEqual(raised.exception.code, 0)
        self.assertEqual(self.snapshot(), before)


if __name__ == "__main__":
    unittest.main()
