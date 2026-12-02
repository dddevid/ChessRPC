(() => {
  const { countChessgroundPieces, cleanText, startReporter } = window.ChessRPC;

  function parseLichessMode(text) {
    const lower = (text || '').toLowerCase();
    if (lower.includes('bullet') || lower.includes('ultrabullet')) return 'bullet';
    if (lower.includes('blitz')) return 'blitz';
    if (lower.includes('rapid')) return 'rapid';
    if (lower.includes('classical')) return 'classical';
    if (lower.includes('correspondence')) return 'daily';
    return 'game';
  }

  function parsePlayerBlock(el) {
    if (!el) return { name: '', rating: '' };
    const link = el.querySelector('.user-link');
    const ratingEl = el.querySelector('rating');
    let name = cleanText(link) || cleanText(el.querySelector('.name'));

    const rating = cleanText(ratingEl).replace(/[^\d?]/g, '');
    return { name, rating };
  }

  function getLichessState() {
    const path = location.pathname;
    const boardEl = document.querySelector('.main-board cg-board, .round__app cg-board, cg-board, .cg-board');
    const cgWrap = boardEl?.closest('.cg-wrap') || document.querySelector('.main-board .cg-wrap, .round__app .cg-wrap, .cg-wrap');
    const bottomClock = document.querySelector('.rclock-bottom');
    const orientation = (cgWrap?.classList.contains('orientation-black') || bottomClock?.classList.contains('rclock-black')) ? 'black' : 'white';

    if (path.startsWith('/training')) {
      const rating = cleanText(document.querySelector('.puzzle__side__user rating, .lpv__side__user rating'));
      return {
        site: 'lichess',
        siteName: 'Lichess.org',
        activity: 'puzzles',
        rating: rating || undefined,
      };
    }

    if (path.startsWith('/study')) {
      const studyName = cleanText(document.querySelector('.study__metadata h2, .study__topics a.active'));
      const materialDiff = countChessgroundPieces(boardEl, orientation);
      return {
        site: 'lichess',
        siteName: 'Lichess.org',
        activity: 'study',
        studyName: studyName || undefined,
        materialDiff,
      };
    }

    if (path.startsWith('/analysis')) {
      const materialDiff = countChessgroundPieces(boardEl, orientation);
      return {
        site: 'lichess',
        siteName: 'Lichess.org',
        activity: 'analysis',
        materialDiff,
      };
    }

    const isTv = path.startsWith('/tv');
    const isGamePage = isTv || Boolean(document.querySelector('.round__app, .game__meta'));

    if (isGamePage && boardEl) {
      const bottomPlayer = parsePlayerBlock(document.querySelector('.ruser-bottom'));
      const topPlayer = parsePlayerBlock(document.querySelector('.ruser-top'));
      const myUsername = cleanText(document.querySelector('#user_tag')).toLowerCase();

      const hasPlayerControls = Boolean(
        document.querySelector('.ricons .resign, .ricons .abort, .ricons .draw-yes, .ricons .takeback-yes, .ricons .rematch')
      );
      const isManipulable = Boolean(cgWrap?.classList.contains('manipulable'));

      let isSpectating = isTv;
      if (!isSpectating) {
        if (myUsername) {
          const bottomMatches = bottomPlayer.name.toLowerCase().includes(myUsername);
          const topMatches = topPlayer.name.toLowerCase().includes(myUsername);
          if (!bottomMatches && !topMatches && !hasPlayerControls) {
            isSpectating = true;
          }
        } else if (!hasPlayerControls && !isManipulable) {
          isSpectating = true;
        }
      }

      const metaText = cleanText(document.querySelector('.game__meta__infos .setup, .game__meta__infos'));
      const mode = parseLichessMode(metaText);
      const materialDiff = countChessgroundPieces(boardEl, orientation);

      if (isSpectating) {
        const whitePlayer = orientation === 'white' ? bottomPlayer.name : topPlayer.name;
        const blackPlayer = orientation === 'white' ? topPlayer.name : bottomPlayer.name;
        return {
          site: 'lichess',
          siteName: 'Lichess.org',
          activity: 'spectating',
          mode,
          perspective: orientation,
          whitePlayer: whitePlayer || 'Bianco',
          blackPlayer: blackPlayer || 'Nero',
          materialDiff,
        };
      }

      const resultText = cleanText(document.querySelector('.result-wrap .result'));
      let result = null;
      if (resultText === '1-0') {
        result = orientation === 'white' ? 'win' : 'loss';
      } else if (resultText === '0-1') {
        result = orientation === 'black' ? 'win' : 'loss';
      } else if (resultText.includes('½')) {
        result = 'draw';
      }

      return {
        site: 'lichess',
        siteName: 'Lichess.org',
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
      site: 'lichess',
      siteName: 'Lichess.org',
      activity: 'browsing',
    };
  }

  startReporter(getLichessState);
})();
