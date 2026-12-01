package com.ironcladrs.events.ui;
public final class CodewordOverlayProbe { public static String word(com.ironcladrs.events.sync.SessionState s) { return s.linked ? CodewordOverlay.codeword(s) : null; } }
