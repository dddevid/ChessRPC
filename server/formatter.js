const SITE_LABELS = {
  lichess: 'Lichess.org',
  chesscom: 'Chess.com',
  chesstempo: 'Chesstempo',
  pychess: 'PyChess',
  chess24: 'Chess24',
};

const ICON_LICHESS = 'https://raw.githubusercontent.com/lichess-org/lila/master/public/apple-touch-icon.png';
const ICON_CHESSCOM = 'https://www.chess.com/bundles/web/favicons/android-chrome-512x512.png';
const ICON_WHITE_KING = 'https://images.chesscomfiles.com/chess-themes/pieces/neo/150/wk.png';
const ICON_BLACK_KING = 'https://images.chesscomfiles.com/chess-themes/pieces/neo/150/bk.png';
const ICON_CHESS_FALLBACK = 'https://images.chesscomfiles.com/chess-themes/pieces/neo/150/wq.png';

const SITE_ASSETS = {
  lichess: ICON_LICHESS,
  chesscom: ICON_CHESSCOM,
  chesstempo: ICON_CHESS_FALLBACK,
  pychess: ICON_CHESS_FALLBACK,
  chess24: ICON_CHESSCOM,
};

const MODE_LABELS = {
  it: {
    bullet: 'Bullet',
    blitz: 'Blitz',
    rapid: 'Rapid',
    classical: 'Classica',
    daily: 'Giornaliera',
    puzzle: 'Puzzle',
    analysis: 'Analisi',
    game: 'Partita',
  },
  en: {
    bullet: 'Bullet',
    blitz: 'Blitz',
    rapid: 'Rapid',
    classical: 'Classical',
    daily: 'Daily',
    puzzle: 'Puzzles',
    analysis: 'Analysis',
    game: 'Game',
  },
};

const TEXT = {
  it: {
    playing: 'In partita',
    playingVs: (opp) => `In partita vs ${opp}`,
    spectating: 'Sta guardando (Spectate)',
    spectatingPlayers: (w, b) => `Spectate: ${w} vs ${b}`,
    puzzles: 'Risolvendo Puzzle',
    puzzleRush: 'Puzzle Rush',
    analysis: 'Analizzando una partita',
    study: 'In uno Studio',
    browsing: (site) => `Navigando su ${site}`,
    winning: (diff) => `In vantaggio (+${diff})`,
    losing: (diff) => `In svantaggio (${diff})`,
    even: 'Pari (0)',
    won: 'Partita Vinta',
    lost: 'Partita Persa',
    draw: 'Patta',
    gameOver: 'Partita terminata',
    white: 'Bianco',
    black: 'Nero',
    openSite: (site) => `Apri ${site}`,
    watchGame: 'Guarda partita',
  },
  en: {
    playing: 'In a game',
    playingVs: (opp) => `Playing vs ${opp}`,
    spectating: 'Spectating a game',
    spectatingPlayers: (w, b) => `Spectating: ${w} vs ${b}`,
    puzzles: 'Solving Puzzles',
    puzzleRush: 'Puzzle Rush',
    analysis: 'Analyzing a game',
    study: 'In a Study',
    browsing: (site) => `Browsing ${site}`,
    winning: (diff) => `Winning (+${diff})`,
    losing: (diff) => `Losing (${diff})`,
    even: 'Equal (0)',
    won: 'Game Won',
    lost: 'Game Lost',
    draw: 'Draw',
    gameOver: 'Game Over',
    white: 'White',
    black: 'Black',
    openSite: (site) => `Open ${site}`,
    watchGame: 'Watch game',
  },
};

export function formatMaterialStatus(diff, lang = 'it') {
  if (typeof diff !== 'number' || Number.isNaN(diff)) return null;
  const t = TEXT[lang] || TEXT.it;
  if (diff > 0) return t.winning(diff);
  if (diff < 0) return t.losing(diff);
  return t.even;
}

function clampText(str, max = 128) {
  if (!str) return undefined;
  const s = String(str).trim();
  if (s.length <= max) return s;
  return s.slice(0, max - 3) + '...';
}

export function buildDiscordActivity(payload, options = {}) {
  const lang = payload.lang || options.language || 'it';
  const t = TEXT[lang] || TEXT.it;
  const modes = MODE_LABELS[lang] || MODE_LABELS.it;
  const siteKey = payload.site || 'lichess';
  const siteName = SITE_LABELS[siteKey] || payload.siteName || 'Chess';
  const modeLabel = payload.mode ? (modes[payload.mode] || payload.mode) : null;

  let details = '';
  let stateParts = [];

  switch (payload.activity) {
    case 'playing': {
      const opp = payload.opponent ? `${payload.opponent}${payload.opponentRating ? ` (${payload.opponentRating})` : ''}` : null;
      details = opp ? t.playingVs(opp) : t.playing;
      if (modeLabel) {
        details = `${modeLabel} • ${details}`;
      }

      if (payload.result === 'win') {
        stateParts.push(t.won);
      } else if (payload.result === 'loss') {
        stateParts.push(t.lost);
      } else if (payload.result === 'draw') {
        stateParts.push(t.draw);
      }

      const matText = formatMaterialStatus(payload.materialDiff, lang);
      if (matText) {
        stateParts.push(matText);
      }

      if (payload.playerColor) {
        stateParts.push(payload.playerColor === 'white' ? t.white : t.black);
      }
      break;
    }

    case 'spectating': {
      if (payload.whitePlayer && payload.blackPlayer) {
        details = t.spectatingPlayers(payload.whitePlayer, payload.blackPlayer);
      } else {
        details = t.spectating;
      }
      if (modeLabel) {
        details = `${modeLabel} • ${details}`;
      }

      const matText = formatMaterialStatus(payload.materialDiff, lang);
      if (matText) {

        const pov = payload.perspective === 'black' ? t.black : t.white;
        stateParts.push(`${pov}: ${matText}`);
      } else {
        stateParts.push(siteName);
      }
      break;
    }

    case 'puzzle_rush': {
      details = t.puzzleRush;
      if (payload.score !== undefined && payload.score !== null) {
        stateParts.push(`Score: ${payload.score}`);
      } else if (payload.rating) {
        stateParts.push(`Rating: ${payload.rating}`);
      }
      break;
    }

    case 'puzzles': {
      details = t.puzzles;
      if (payload.rating) {
        stateParts.push(`Rating: ${payload.rating}`);
      }
      break;
    }

    case 'analysis': {
      details = t.analysis;
      const matText = formatMaterialStatus(payload.materialDiff, lang);
      if (matText) {
        stateParts.push(matText);
      }
      break;
    }

    case 'study': {
      details = payload.studyName ? `${t.study}: ${payload.studyName}` : t.study;
      const matText = formatMaterialStatus(payload.materialDiff, lang);
      if (matText) {
        stateParts.push(matText);
      }
      break;
    }

    default: {
      details = t.browsing(siteName);
      break;
    }
  }

  const activity = {
    details: clampText(details),
    state: clampText(stateParts.join(' | ') || siteName),
    largeImageKey: SITE_ASSETS[siteKey] || ICON_CHESS_FALLBACK,
    largeImageText: clampText(`${siteName}${payload.playerRating ? ` (${payload.playerRating})` : ''}`),
    instance: false,
  };

  if (payload.startedAt && (payload.activity === 'playing' || payload.activity === 'spectating')) {
    activity.startTimestamp = payload.startedAt;
  }

  if (payload.activity === 'playing') {
    if (payload.playerColor === 'white') {
      activity.smallImageKey = ICON_WHITE_KING;
      activity.smallImageText = t.white;
    } else if (payload.playerColor === 'black') {
      activity.smallImageKey = ICON_BLACK_KING;
      activity.smallImageText = t.black;
    }
  } else if (payload.activity === 'spectating') {
    activity.smallImageKey = ICON_CHESS_FALLBACK;
    activity.smallImageText = t.spectating;
  }

  if (options.showButtons !== false && payload.url && /^https?:\/\//i.test(payload.url)) {
    const label = payload.activity === 'spectating' ? t.watchGame : t.openSite(siteName);
    activity.buttons = [
      {
        label: clampText(label, 32),
        url: payload.url,
      },
    ];
  }

  return activity;
}
