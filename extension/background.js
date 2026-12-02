if (typeof ChessRpcMobile === 'undefined' && typeof importScripts === 'function') {
  importScripts('gateway.js');
}

const BRIDGE_URL = 'http://127.0.0.1:48291';

const tabStates = new Map();

const DEFAULT_SETTINGS = {
  enabled: true,
  language: 'it',
  showOpponent: true,
  mode: 'bridge',
  discordToken: '',
  clientId: '1577430814134894652',
};

let gatewayClient = null;
let lastGatewayActivity = null;

function ensureGatewayClient() {
  if (!gatewayClient && typeof ChessRpcMobile !== 'undefined') {
    gatewayClient = new ChessRpcMobile.DiscordGatewayClient({
      onStatusChange: () => {

      },
    });
  }
  return gatewayClient;
}

async function getSettings() {
  const stored = await chrome.storage.local.get(DEFAULT_SETTINGS);
  return { ...DEFAULT_SETTINGS, ...stored };
}

function pickBestTabState() {
  const now = Date.now();
  let best = null;
  for (const [tabId, entry] of tabStates.entries()) {
    if (now - entry.updatedAt > 25000) {
      tabStates.delete(tabId);
      continue;
    }
    if (!best) {
      best = entry;
      continue;
    }
    const entryPriority = getPriority(entry);
    const bestPriority = getPriority(best);
    if (
      entryPriority > bestPriority ||
      (entryPriority === bestPriority && entry.updatedAt > best.updatedAt)
    ) {
      best = entry;
    }
  }
  return best;
}

function getPriority(entry) {
  let score = 0;
  if (entry.isActiveTab) score += 100;
  if (entry.payload.activity === 'playing') score += 50;
  else if (entry.payload.activity === 'spectating') score += 40;
  else if (entry.payload.activity === 'puzzles' || entry.payload.activity === 'puzzle_rush') score += 30;
  else if (entry.payload.activity === 'analysis' || entry.payload.activity === 'study') score += 20;
  return score;
}

async function syncPresence() {
  const settings = await getSettings();

  if (settings.mode === 'gateway') {
    const gw = ensureGatewayClient();
    if (!gw) return;

    if (!settings.enabled) {
      lastGatewayActivity = null;
      gw.clearActivity();
      return;
    }

    if (settings.discordToken) {
      gw.setToken(settings.discordToken);
    } else {
      gw.disconnect();
      return;
    }

    const best = pickBestTabState();
    if (!best) {
      lastGatewayActivity = null;
      gw.clearActivity();
      return;
    }

    const payload = { ...best.payload, lang: settings.language };
    if (!settings.showOpponent) {
      delete payload.opponent;
      delete payload.opponentRating;
    }

    const activity = ChessRpcMobile.buildGatewayActivity(payload, {
      language: settings.language,
      clientId: settings.clientId,
    });
    lastGatewayActivity = activity;
    gw.setActivity(activity);
    return;
  }

  if (gatewayClient) {
    gatewayClient.disconnect();
    lastGatewayActivity = null;
  }

  if (!settings.enabled) {
    await sendClear();
    return;
  }

  const best = pickBestTabState();
  if (!best) {
    await sendClear();
    return;
  }

  const payload = {
    ...best.payload,
    lang: settings.language,
  };

  if (!settings.showOpponent) {
    delete payload.opponent;
    delete payload.opponentRating;
  }

  try {
    await fetch(`${BRIDGE_URL}/presence`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
  } catch {

  }
}

async function sendClear() {
  try {
    await fetch(`${BRIDGE_URL}/clear`, { method: 'POST' });
  } catch {

  }
}

chrome.runtime.onMessage.addListener((message, sender, sendResponse) => {
  if (message?.type === 'CHESS_STATE_UPDATE' && sender.tab?.id !== undefined) {
    const tabId = sender.tab.id;
    tabStates.set(tabId, {
      payload: message.payload,
      updatedAt: Date.now(),
      isActiveTab: Boolean(sender.tab.active),
    });
    syncPresence();
    sendResponse({ ok: true });
    return true;
  }

  if (message?.type === 'SETTINGS_CHANGED') {
    syncPresence();
    sendResponse({ ok: true });
    return true;
  }

  if (message?.type === 'GET_STATUS') {
    const best = pickBestTabState();
    getSettings().then((settings) => {
      sendResponse({
        ok: true,
        mode: settings.mode,
        hasToken: Boolean(settings.discordToken),
        gatewayState: gatewayClient ? gatewayClient.getState() : null,
        currentActivity: lastGatewayActivity,
        activeState: best ? best.payload : null,
        tabCount: tabStates.size,
      });
    });
    return true;
  }

  return false;
});

chrome.tabs.onRemoved.addListener((tabId) => {
  if (tabStates.has(tabId)) {
    tabStates.delete(tabId);
    syncPresence();
  }
});

chrome.tabs.onActivated.addListener(({ tabId }) => {
  for (const [id, entry] of tabStates.entries()) {
    entry.isActiveTab = id === tabId;
  }
  syncPresence();
});

getSettings().then((settings) => {
  if (settings.enabled && settings.mode === 'gateway' && settings.discordToken) {
    const gw = ensureGatewayClient();
    if (gw) {
      gw.setToken(settings.discordToken);
    }
  }
});
