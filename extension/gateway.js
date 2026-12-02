((global) => {
  const DEFAULT_CLIENT_ID = '1577430814134894652';
  const GATEWAY_URL = 'wss://gateway.discord.gg/?v=10&encoding=json';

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
      white: 'Bianco',
      black: 'Nero',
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
      white: 'White',
      black: 'Black',
    },
  };

  function clampText(str, max = 128) {
    if (!str) return undefined;
    const s = String(str).trim();
    if (s.length <= max) return s;
    return s.slice(0, max - 3) + '...';
  }

  function formatMaterialStatus(diff, lang = 'it') {
    if (typeof diff !== 'number' || Number.isNaN(diff)) return null;
    const t = TEXT[lang] || TEXT.it;
    if (diff > 0) return t.winning(diff);
    if (diff < 0) return t.losing(diff);
    return t.even;
  }

  function buildGatewayActivity(payload, options = {}) {
    const lang = payload.lang || options.language || 'it';
    const t = TEXT[lang] || TEXT.it;
    const modes = MODE_LABELS[lang] || MODE_LABELS.it;
    const siteKey = payload.site || 'lichess';
    const siteName = SITE_LABELS[siteKey] || payload.siteName || 'Chess';
    const modeLabel = payload.mode ? (modes[payload.mode] || payload.mode) : null;

    let details = '';
    const stateParts = [];

    switch (payload.activity) {
      case 'playing': {
        const opp = payload.opponent
          ? `${payload.opponent}${payload.opponentRating ? ` (${payload.opponentRating})` : ''}`
          : null;
        details = opp ? t.playingVs(opp) : t.playing;
        if (modeLabel) details = `${modeLabel} • ${details}`;

        if (payload.result === 'win') stateParts.push(t.won);
        else if (payload.result === 'loss') stateParts.push(t.lost);
        else if (payload.result === 'draw') stateParts.push(t.draw);

        const matText = formatMaterialStatus(payload.materialDiff, lang);
        if (matText) stateParts.push(matText);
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
        if (modeLabel) details = `${modeLabel} • ${details}`;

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
        if (payload.rating) stateParts.push(`Rating: ${payload.rating}`);
        break;
      }
      case 'analysis': {
        details = t.analysis;
        const matText = formatMaterialStatus(payload.materialDiff, lang);
        if (matText) stateParts.push(matText);
        break;
      }
      case 'study': {
        details = payload.studyName ? `${t.study}: ${payload.studyName}` : t.study;
        const matText = formatMaterialStatus(payload.materialDiff, lang);
        if (matText) stateParts.push(matText);
        break;
      }
      default: {
        details = t.browsing(siteName);
        break;
      }
    }

    const activity = {
      name: siteName,
      type: 0,
      application_id: String(options.clientId || DEFAULT_CLIENT_ID),
      details: clampText(details),
      state: clampText(stateParts.join(' | ') || siteName),
      assets: {
        large_image: SITE_ASSETS[siteKey] || ICON_CHESS_FALLBACK,
        large_text: clampText(`${siteName}${payload.playerRating ? ` (${payload.playerRating})` : ''}`),
      },
    };

    if (payload.startedAt && (payload.activity === 'playing' || payload.activity === 'spectating')) {
      activity.timestamps = { start: payload.startedAt };
    }

    if (payload.activity === 'playing') {
      if (payload.playerColor === 'white') {
        activity.assets.small_image = ICON_WHITE_KING;
        activity.assets.small_text = t.white;
      } else if (payload.playerColor === 'black') {
        activity.assets.small_image = ICON_BLACK_KING;
        activity.assets.small_text = t.black;
      }
    } else if (payload.activity === 'spectating') {
      activity.assets.small_image = ICON_CHESS_FALLBACK;
      activity.assets.small_text = t.spectating;
    }

    return activity;
  }

  class DiscordGatewayClient {
    constructor(options = {}) {
      this.token = (options.token || '').trim();
      this.onStatusChange = options.onStatusChange || (() => {});
      this.ws = null;
      this.heartbeatTimer = null;
      this.reconnectTimer = null;
      this.seq = null;
      this.status = 'disconnected';
      this.username = null;
      this.lastError = null;
      this.pendingActivity = null;
      this.manualClose = false;
    }

    setToken(token) {
      const clean = (token || '').trim();
      if (clean === this.token) return;
      this.token = clean;
      if (this.ws) this.disconnect();
      if (this.token) this.connect();
    }

    getState() {
      return {
        status: this.status,
        connected: this.status === 'connected',
        username: this.username,
        error: this.lastError,
      };
    }

    _updateStatus(status, extra = {}) {
      this.status = status;
      if (extra.username !== undefined) this.username = extra.username;
      if (extra.error !== undefined) this.lastError = extra.error;
      this.onStatusChange(this.getState());
    }

    connect() {
      if (!this.token) {
        this._updateStatus('disconnected', { error: 'Token mancante' });
        return;
      }
      if (
        this.ws &&
        (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)
      ) {
        return;
      }

      this.manualClose = false;
      this._clearTimers();
      this._updateStatus('connecting', { error: null });

      try {
        const ws = new WebSocket(GATEWAY_URL);
        this.ws = ws;

        ws.addEventListener('message', (event) => this._handleMessage(event.data));

        ws.addEventListener('close', (event) => {
          this._clearTimers();
          this.ws = null;
          if (this.manualClose) {
            this._updateStatus('disconnected', { username: null });
            return;
          }
          if (event.code === 4004) {
            this._updateStatus('error', { username: null, error: 'Token non valido (4004)' });
            return;
          }
          this._updateStatus('connecting', {
            username: null,
            error: `Riconnessione (${event.code})...`,
          });
          this.reconnectTimer = setTimeout(() => this.connect(), 5000);
        });

        ws.addEventListener('error', () => {
          if (this.status !== 'error') {
            this._updateStatus('error', { error: 'Errore connessione Gateway' });
          }
        });
      } catch (err) {
        this._updateStatus('error', { error: err.message });
      }
    }

    disconnect() {
      this.manualClose = true;
      this._clearTimers();
      if (this.ws) {
        try {
          this.ws.close(1000, 'Client disconnect');
        } catch {

        }
        this.ws = null;
      }
      this._updateStatus('disconnected', { username: null, error: null });
    }

    _clearTimers() {
      if (this.heartbeatTimer) {
        clearInterval(this.heartbeatTimer);
        this.heartbeatTimer = null;
      }
      if (this.reconnectTimer) {
        clearTimeout(this.reconnectTimer);
        this.reconnectTimer = null;
      }
    }

    _send(payload) {
      if (this.ws && this.ws.readyState === WebSocket.OPEN) {
        this.ws.send(JSON.stringify(payload));
      }
    }

    _handleMessage(raw) {
      let msg;
      try {
        msg = JSON.parse(typeof raw === 'string' ? raw : String(raw));
      } catch {
        return;
      }

      if (msg.s !== null && msg.s !== undefined) {
        this.seq = msg.s;
      }

      switch (msg.op) {
        case 10: {
          const interval = msg.d?.heartbeat_interval || 41250;
          if (this.heartbeatTimer) clearInterval(this.heartbeatTimer);
          this.heartbeatTimer = setInterval(() => {
            this._send({ op: 1, d: this.seq });
          }, interval);
          this._identify();
          break;
        }
        case 1:
          this._send({ op: 1, d: this.seq });
          break;
        case 7:
          if (this.ws) this.ws.close(4000, 'Reconnect');
          break;
        case 9:
          setTimeout(() => this._identify(), 2000);
          break;
        case 0:
          if (msg.t === 'READY') {
            const username = msg.d?.user?.username || 'Utente';
            this._updateStatus('connected', { username, error: null });
            if (this.pendingActivity) {
              this._sendPresence(this.pendingActivity);
            }
          }
          break;
        default:
          break;
      }
    }

    _identify() {
      this._send({
        op: 2,
        d: {
          token: this.token,
          intents: 0,
          properties: {
            os: 'android',
            browser: 'Discord Android',
            device: 'Discord Android',
          },
          presence: {
            status: 'online',
            afk: false,
            activities: this.pendingActivity ? [this.pendingActivity] : [],
          },
        },
      });
    }

    _sendPresence(activity) {
      this._send({
        op: 3,
        d: {
          since: activity ? Date.now() : null,
          activities: activity ? [activity] : [],
          status: 'online',
          afk: false,
        },
      });
    }

    setActivity(activity) {
      this.pendingActivity = activity;
      if (this.status === 'connected') {
        this._sendPresence(activity);
      } else if (this.token && this.status === 'disconnected') {
        this.connect();
      }
    }

    clearActivity() {
      this.pendingActivity = null;
      if (this.status === 'connected') {
        this._sendPresence(null);
      }
    }
  }

  global.ChessRpcMobile = {
    DEFAULT_CLIENT_ID,
    buildGatewayActivity,
    formatMaterialStatus,
    DiscordGatewayClient,
  };
})(typeof globalThis !== 'undefined' ? globalThis : self);
