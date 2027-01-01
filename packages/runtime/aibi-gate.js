function aibiGate(s) {
  if (s.cancelled || s.stale || s.error || s.challenge || s.loginRequired) {
    return "block";
  }
  if (s.ambiguous || s.attachmentsReady === false) {
    return "wait";
  }
  if (s.phase === "send") {
    if (s.ready === true && !s.attempted && !s.generating) {
      return "send";
    }
    return "wait";
  }
  if (s.phase === "result") {
    if (s.fresh === true && s.stable === true && !s.generating && !s.applied) {
      return "accept";
    }
    return "wait";
  }
  return "block";
}
