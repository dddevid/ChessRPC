(() => {
  const PIECE_VALUES = {
    p: 1,
    n: 3,
    b: 3,
    r: 5,
    q: 9,
    pawn: 1,
    knight: 3,
    bishop: 3,
    rook: 5,
    queen: 9,
  };

  function computeMaterialFromCounts(whitePieces, blackPieces, perspective = 'white') {
    let whiteTotal = 0;
    let blackTotal = 0;

    for (const [piece, count] of Object.entries(whitePieces)) {
      whiteTotal += (PIECE_VALUES[piece] || 0) * count;
    }
    for (const [piece, count] of Object.entries(blackPieces)) {
      blackTotal += (PIECE_VALUES[piece] || 0) * count;
    }

    const diff = perspective === 'black' ? blackTotal - whiteTotal : whiteTotal - blackTotal;
    return { whiteTotal, blackTotal, diff };
  }

  function countChessgroundPieces(boardEl, perspective = 'white') {
    if (!boardEl) return null;
    const pieces = boardEl.querySelectorAll('piece');
    if (!pieces.length) return null;

    let whiteTotal = 0;
    let blackTotal = 0;
    let hasKing = false;

    for (const el of pieces) {
      if (el.classList.contains('ghost') || el.classList.contains('anim')) continue;
      const cls = el.className;
      const isWhite = cls.includes('white');
      const isBlack = cls.includes('black');
      if (!isWhite && !isBlack) continue;

      if (cls.includes('king')) {
        hasKing = true;
        continue;
      }

      let val = 0;
      if (cls.includes('pawn')) val = 1;
      else if (cls.includes('knight') || cls.includes('bishop')) val = 3;
      else if (cls.includes('rook')) val = 5;
      else if (cls.includes('queen')) val = 9;

      if (isWhite) whiteTotal += val;
      else blackTotal += val;
    }

    if (!hasKing) return null;
    return perspective === 'black' ? blackTotal - whiteTotal : whiteTotal - blackTotal;
  }

  function countChesscomPieces(boardEl, perspective = 'white') {
    if (!boardEl) return null;
    const pieces = boardEl.querySelectorAll('.piece');
    if (!pieces.length) return null;

    let whiteTotal = 0;
    let blackTotal = 0;
    let hasKing = false;

    for (const el of pieces) {
      for (const token of el.classList) {
        if (token.length === 2 && (token[0] === 'w' || token[0] === 'b')) {
          const side = token[0];
          const type = token[1];
          if (type === 'k') {
            hasKing = true;
            break;
          }
          const val = PIECE_VALUES[type] || 0;
          if (val > 0) {
            if (side === 'w') whiteTotal += val;
            else blackTotal += val;
            break;
          }
        }
      }
    }

    if (!hasKing) return null;
    return perspective === 'black' ? blackTotal - whiteTotal : whiteTotal - blackTotal;
  }

  function cleanText(el) {
    return el ? el.textContent.replace(/\s+/g, ' ').trim() : '';
  }

  function startReporter(getStateFn) {
    let lastUrl = location.href;
    let gameStartedAt = Date.now();
    let debounceTimer = null;

    function sendUpdate() {
      if (location.href !== lastUrl) {
        lastUrl = location.href;
        gameStartedAt = Date.now();
      }

      try {
        const state = getStateFn();
        if (!state) return;

        const payload = {
          ...state,
          url: location.href,
          startedAt: state.startedAt || gameStartedAt,
        };

        chrome.runtime.sendMessage({
          type: 'CHESS_STATE_UPDATE',
          payload,
        });
      } catch {

      }
    }

    function scheduleUpdate() {
      clearTimeout(debounceTimer);
      debounceTimer = setTimeout(sendUpdate, 250);
    }

    const observer = new MutationObserver(scheduleUpdate);
    observer.observe(document.body, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['class'],
    });

    setInterval(sendUpdate, 4000);
    document.addEventListener('visibilitychange', sendUpdate);
    window.addEventListener('popstate', sendUpdate);
    sendUpdate();
  }

  window.ChessRPC = {
    PIECE_VALUES,
    computeMaterialFromCounts,
    countChessgroundPieces,
    countChesscomPieces,
    cleanText,
    startReporter,
  };
})();
