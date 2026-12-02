const GATEWAY_URL = 'wss://gateway.discord.gg/?v=10&encoding=json';

const SITE_NAMES = {
  lichess: 'Lichess.org',
  chesscom: 'Chess.com',
  chesstempo: 'Chesstempo',
  pychess: 'PyChess',
  chess24: 'Chess24',
};

export function toGatewayActivity(rpcActivity, payload = {}, clientId = '') {
  const siteKey = payload.site || 'lichess';
  const name = SITE_NAMES[siteKey] || payload.siteName || 'Chess';

  const activity = {
    name,
    type: 0,
    details: rpcActivity.details,
    state: rpcActivity.state,
  };

  if (clientId) {
    activity.application_id = String(clientId);
  }

  if (rpcActivity.startTimestamp) {
    activity.timestamps = { start: rpcActivity.startTimestamp };
  }

  const assets = {};
  if (rpcActivity.largeImageKey) assets.large_image = rpcActivity.largeImageKey;
  if (rpcActivity.largeImageText) assets.large_text = rpcActivity.largeImageText;
  if (rpcActivity.smallImageKey) assets.small_image = rpcActivity.smallImageKey;
  if (rpcActivity.smallImageText) assets.small_text = rpcActivity.smallImageText;

  if (Object.keys(assets).length > 0) {
    activity.assets = assets;
  }

  return activity;
}

export class DiscordGatewayClient {

  constructor(options = {}) {
    this.token = (options.token || '').trim();
    this.onStatusChange = options.onStatusChange || (() => {});
    this.onLog = options.onLog || (() => {});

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
    if (this.ws) {
      this.disconnect();
    }
    if (this.token) {
      this.connect();
    }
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
    if (this.ws && (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)) {
      return;
    }

    this.manualClose = false;
    this._clearTimers();
    this._updateStatus('connecting', { error: null });

    try {
      const ws = new WebSocket(GATEWAY_URL);
      this.ws = ws;

      ws.addEventListener('open', () => {
        this.onLog('Connesso al Gateway Discord...');
      });

      ws.addEventListener('message', (event) => {
        this._handleMessage(event.data);
      });

      ws.addEventListener('close', (event) => {
        this._clearTimers();
        this.ws = null;
        const code = event.code;
        if (this.manualClose) {
          this._updateStatus('disconnected', { username: null });
          return;
        }

        if (code === 4004) {
          this.onLog('Token Discord non valido (4004).');
          this._updateStatus('error', { username: null, error: 'Token non valido' });
          return;
        }
        this.onLog(`Gateway chiuso (${code}). Riconnessione tra 5s...`);
        this._updateStatus('connecting', { username: null, error: `Riconnessione (${code})...` });
        this.reconnectTimer = setTimeout(() => this.connect(), 5000);
      });

      ws.addEventListener('error', () => {
        this.onLog('Errore WebSocket Gateway Discord.');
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
        this._startHeartbeat(interval);
        this._identify();
        break;
      }
      case 1: {

        this._send({ op: 1, d: this.seq });
        break;
      }
      case 7: {

        this.onLog('Gateway ha richiesto riconnessione (op 7).');
        if (this.ws) this.ws.close(4000, 'Reconnect requested');
        break;
      }
      case 9: {

        this.onLog('Sessione non valida (op 9).');
        setTimeout(() => this._identify(), 2000);
        break;
      }
      case 0: {

        if (msg.t === 'READY') {
          const username = msg.d?.user?.username || 'Utente';
          this.onLog(`Gateway pronto come ${username}`);
          this._updateStatus('connected', { username, error: null });
          if (this.pendingActivity) {
            this._sendPresence(this.pendingActivity);
          }
        }
        break;
      }
      default:
        break;
    }
  }

  _startHeartbeat(intervalMs) {
    if (this.heartbeatTimer) clearInterval(this.heartbeatTimer);
    this.heartbeatTimer = setInterval(() => {
      this._send({ op: 1, d: this.seq });
    }, intervalMs);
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

  setActivity(gatewayActivity) {
    this.pendingActivity = gatewayActivity;
    if (this.status === 'connected') {
      this._sendPresence(gatewayActivity);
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
