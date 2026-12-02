(() => {
  const { countChesscomPieces, cleanText, startReporter } = window.ChessRPC;

  function parseChesscomMode() {
    const path = location.pathname.toLowerCase();
    if (path.includes('/daily')) return 'daily';
    const text = (
      cleanText(document.querySelector('.game-info-component, .time-selector-button-component, .board-layout-sidebar')) +
      ' ' +
      document.title
    ).toLowerCase();

    if (text.includes('bullet')) return 'bullet';
    if (text.includes('blitz')) return 'blitz';
    if (text.includes('rapid')) return 'rapid';
    if (text.includes('daily') || text.includes('giornalier')) return 'daily';
    return 'game';
  }

  function parsePlayer(selector) {
    const root = document.querySelector(selector);
    if (!root) return { name: '', rating: '' };
    const name = cleanText(
      root.querySelector('.user-username-component, [data-test-element="user-tagline-username"], .cc-user-username-component')
    );
    const ratingRaw = cleanText(
      root.querySelector('.user-tagline-rating, .cc-user-rating-component, [data-test-element="user-tagline-rating"]')
    );
    const rating = ratingRaw.replace(/[^\d]/g, '');
    return { name, rating };
  }

  function getChesscomState() {
    const path = location.pathname.toLowerCase();
    const boardEl = document.querySelector('wc-chess-board, .board, #board-layout-chessboard');
    const bottomClock = document.querySelector('#board-layout-player-bottom .clock-component, .player-bottom .clock-component');
    const isFlipped = Boolean(
      boardEl?.classList.contains('flipped') ||
      boardEl?.hasAttribute('flipped') ||
      boardEl?.querySelector('.board.flipped, .flipped') ||
      bottomClock?.classList.contains('clock-black')
    );
    const orientation = isFlipped ? 'black' : 'white';

    if (path.startsWith('/puzzles/rush') || path.startsWith('/puzzles/battle')) {
      const score = cleanText(document.querySelector('.streak-score-component, .puzzle-rush-score, .battle-score-component'));
      return {
        site: 'chesscom',
        siteName: 'Chess.com',
        activity: 'puzzle_rush',
        score: score || undefined,
      };
    }

    if (path.startsWith('/puzzles')) {
      const rating = cleanText(
        document.querySelector('.rated-sidebar-rating, .sidebar-rating-component, .cc-text-rating')
      ).replace(/[^\d]/g, '');
      return {
        site: 'chesscom',
        siteName: 'Chess.com',
        activity: 'puzzles',
        rating: rating || undefined,
      };
    }

    if (path.startsWith('/analysis')) {
      const materialDiff = countChesscomPieces(boardEl, orientation);
      return {
        site: 'chesscom',
        siteName: 'Chess.com',
        activity: 'analysis',
        materialDiff,
      };
    }

    const isWatchRoute = path.startsWith('/watch') || path.startsWith('/events') || path.startsWith('/tv');
    const isGameRoute =
      isWatchRoute ||
      path.startsWith('/game/') ||
      path.startsWith('/play/online') ||
      path.startsWith('/play/computer');

    if (isGameRoute && boardEl) {
      const bottomPlayer = parsePlayer('#board-layout-player-bottom, .player-bottom');
      const topPlayer = parsePlayer('#board-layout-player-top, .player-top');
      const materialDiff = countChesscomPieces(boardEl, orientation);
      const mode = parseChesscomMode();

      const hasPlayerControls = Boolean(
        document.querySelector(
          '.resign-button-component, [data-cy="resign-button"], .draw-button-component, .abort-button-component, [aria-label*="Resign"], [aria-label*="Abbandona"]'
        )
      );
      const hasGameOverModal = Boolean(
        document.querySelector('.game-over-modal-content, .game-over-header-component')
      );

      const isSpectating = isWatchRoute || (!hasPlayerControls && !hasGameOverModal && path.startsWith('/game/'));

      if (isSpectating) {
        const whitePlayer = orientation === 'white' ? bottomPlayer.name : topPlayer.name;
        const blackPlayer = orientation === 'white' ? topPlayer.name : bottomPlayer.name;
        return {
          site: 'chesscom',
          siteName: 'Chess.com',
          activity: 'spectating',
          mode,
          perspective: orientation,
          whitePlayer: whitePlayer || 'Bianco',
          blackPlayer: blackPlayer || 'Nero',
          materialDiff,
        };
      }

      let result = null;
      const modalTitle = cleanText(document.querySelector('.game-over-header-component .header-title-component, .game-over-modal-content h3')).toLowerCase();
      if (modalTitle) {
        if (modalTitle.includes('won') || modalTitle.includes('vinto') || modalTitle.includes('vittoria')) {
          result = 'win';
        } else if (modalTitle.includes('lost') || modalTitle.includes('perso') || modalTitle.includes('sconfitta')) {
          result = 'loss';
        } else if (modalTitle.includes('draw') || modalTitle.includes('patta')) {
          result = 'draw';
        }
      }

      return {
        site: 'chesscom',
        siteName: 'Chess.com',
        activity: 'playing',
        mode,
        playerColor: orientation,
        playerRating: bottomPlayer.rating || undefined,
        opponent: topPlayer.name || undefined,
        opponentRating: topPlayer.rating || undefined,
        materialDiff,
        result,
      };
    }

    return {
      site: 'chesscom',
      siteName: 'Chess.com',
      activity: 'browsing',
    };
  }

  startReporter(getChesscomState);
})();
