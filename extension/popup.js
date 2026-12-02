const BRIDGE_URL = 'http://127.0.0.1:48291';

const I18N = {
  it: {
    switchTitle: 'Attiva / Disattiva RPC',
    bridgeLocal: 'Bridge locale',
    mobileMode: 'Modalità Mobile',
    checking: 'Controllo...',
    previewHeader: 'Stato attuale',
    noChessSite: 'Nessun sito di scacchi attivo',
    openToStart: 'Apri Lichess o Chess.com per iniziare',
    modeLabel: 'Modalità',
    optBridge: 'PC (Bridge locale)',
    optGateway: 'Android / Mobile',
    tokenLabel: 'Token Discord (solo Mobile/Android)',
    tokenPlaceholder: 'Incolla token Discord...',
    save: 'Salva',
    tokenHint: 'Su Android (Firefox Nightly / Kiwi / Lemur) si connette direttamente a Discord senza PC.',
    langLabel: 'Lingua',
    opponentLabel: 'Mostra avversario',
    activityPrefix: 'Attività',
    materialPrefix: 'Materiale',
    extError: 'Errore estensione',
    missingToken: 'Manca Token',
    enterToken: 'Inserisci Token',
    gatewayActive: 'Gateway Attivo',
    connected: 'Connesso',
    connecting: 'Connessione...',
    disconnected: 'Disconnesso',
    online: 'Online',
    missingClientId: 'Manca Client ID',
    waitingDiscord: 'In attesa di Discord',
    offlineService: 'Offline (avvia servizio)',
    offlineDisconnected: 'Sconnesso',
  },
  en: {
    switchTitle: 'Enable / Disable RPC',
    bridgeLocal: 'Local bridge',
    mobileMode: 'Mobile mode',
    checking: 'Checking...',
    previewHeader: 'Current status',
    noChessSite: 'No active chess site',
    openToStart: 'Open Lichess or Chess.com to start',
    modeLabel: 'Mode',
    optBridge: 'PC (Local bridge)',
    optGateway: 'Android / Mobile',
    tokenLabel: 'Discord Token (Mobile/Android only)',
    tokenPlaceholder: 'Paste Discord token...',
    save: 'Save',
    tokenHint: 'On Android (Firefox Nightly / Kiwi / Lemur) it connects directly to Discord without a PC.',
    langLabel: 'Language',
    opponentLabel: 'Show opponent',
    activityPrefix: 'Activity',
    materialPrefix: 'Material',
    extError: 'Extension error',
    missingToken: 'Missing Token',
    enterToken: 'Enter Token',
    gatewayActive: 'Gateway Active',
    connected: 'Connected',
    connecting: 'Connecting...',
    disconnected: 'Disconnected',
    online: 'Online',
    missingClientId: 'Missing Client ID',
    waitingDiscord: 'Waiting for Discord',
    offlineService: 'Offline (start service)',
    offlineDisconnected: 'Disconnected',
  },
};

const enabledToggle = document.getElementById('enabledToggle');
const enabledSwitch = document.getElementById('enabledSwitch');
const modeSelect = document.getElementById('modeSelect');
const gatewayBox = document.getElementById('gatewayBox');
const tokenInput = document.getElementById('tokenInput');
const saveTokenBtn = document.getElementById('saveTokenBtn');
const langSelect = document.getElementById('langSelect');
const opponentToggle = document.getElementById('opponentToggle');
const bridgeLabel = document.getElementById('bridgeLabel');
const bridgeStatus = document.getElementById('bridgeStatus');
const discordStatus = document.getElementById('discordStatus');
const previewHeader = document.getElementById('previewHeader');
const previewSite = document.getElementById('previewSite');
const previewDetails = document.getElementById('previewDetails');
const previewState = document.getElementById('previewState');

function t() {
  return I18N[langSelect.value] || I18N.it;
}

function applyUiLanguage() {
  const s = t();
  document.documentElement.lang = langSelect.value === 'en' ? 'en' : 'it';
  enabledSwitch.title = s.switchTitle;
  previewHeader.textContent = s.previewHeader;
  document.getElementById('modeLabel').textContent = s.modeLabel;
  document.getElementById('optBridge').textContent = s.optBridge;
  document.getElementById('optGateway').textContent = s.optGateway;
  document.getElementById('tokenLabel').textContent = s.tokenLabel;
  tokenInput.placeholder = s.tokenPlaceholder;
  saveTokenBtn.textContent = s.save;
  document.getElementById('tokenHint').textContent = s.tokenHint;
  document.getElementById('langLabel').textContent = s.langLabel;
  document.getElementById('opponentLabel').textContent = s.opponentLabel;
  updateModeVisibility(modeSelect.value);
}

function updateModeVisibility(mode) {
  const s = t();
  if (mode === 'gateway') {
    gatewayBox.classList.remove('hidden');
    bridgeLabel.textContent = s.mobileMode;
  } else {
    gatewayBox.classList.add('hidden');
    bridgeLabel.textContent = s.bridgeLocal;
  }
}

async function loadSettings() {
  const defaultLang = navigator.language && navigator.language.toLowerCase().startsWith('it') ? 'it' : 'en';
  const stored = await chrome.storage.local.get({
    enabled: true,
    language: defaultLang,
    showOpponent: true,
    mode: 'bridge',
    discordToken: '',
  });
  enabledToggle.checked = stored.enabled;
  modeSelect.value = stored.mode;
  tokenInput.value = stored.discordToken || '';
  langSelect.value = stored.language;
  opponentToggle.checked = stored.showOpponent;
  applyUiLanguage();
}

async function saveSettings() {
  const mode = modeSelect.value;
  applyUiLanguage();
  await chrome.storage.local.set({
    enabled: enabledToggle.checked,
    mode,
    discordToken: tokenInput.value.trim(),
    language: langSelect.value,
    showOpponent: opponentToggle.checked,
  });
  chrome.runtime.sendMessage({ type: 'SETTINGS_CHANGED' });
  refreshStatus();
}

function setBadge(el, text, kind) {
  el.textContent = text;
  el.className = `badge badge-${kind}`;
}

function renderActiveStateFallback(resp) {
  const l = t();
  if (resp?.activeState) {
    const s = resp.activeState;
    previewSite.textContent = s.siteName || s.site;
    previewDetails.textContent = `${l.activityPrefix}: ${s.activity}`;
    if (typeof s.materialDiff === 'number') {
      const sign = s.materialDiff > 0 ? `+${s.materialDiff}` : `${s.materialDiff}`;
      previewState.textContent = `${l.materialPrefix}: ${sign}`;
      previewState.className = 'preview-state';
      if (s.materialDiff < 0) previewState.classList.add('losing');
      else if (s.materialDiff === 0) previewState.classList.add('neutral');
    } else {
      previewState.textContent = '';
    }
  } else {
    previewSite.textContent = l.noChessSite;
    previewDetails.textContent = l.openToStart;
    previewState.textContent = '';
  }
}

async function refreshStatus() {
  const l = t();
  const mode = modeSelect.value;

  if (mode === 'gateway') {
    chrome.runtime.sendMessage({ type: 'GET_STATUS' }, (resp) => {
      if (!resp) {
        setBadge(bridgeStatus, 'Gateway', 'warn');
        setBadge(discordStatus, l.extError, 'err');
        return;
      }

      if (!resp.hasToken) {
        setBadge(bridgeStatus, l.missingToken, 'warn');
        setBadge(discordStatus, l.enterToken, 'warn');
      } else if (resp.gatewayState?.connected) {
        setBadge(bridgeStatus, l.gatewayActive, 'ok');
        const user = resp.gatewayState.username ? ` (${resp.gatewayState.username})` : '';
        setBadge(discordStatus, `${l.connected}${user}`, 'ok');
      } else if (resp.gatewayState?.status === 'connecting') {
        setBadge(bridgeStatus, 'Gateway', 'warn');
        setBadge(discordStatus, l.connecting, 'warn');
      } else {
        setBadge(bridgeStatus, 'Gateway', 'err');
        setBadge(discordStatus, resp.gatewayState?.error || l.disconnected, 'err');
      }

      if (resp.currentActivity) {
        previewSite.textContent = resp.currentActivity.name || 'Chess';
        previewDetails.textContent = resp.currentActivity.details || '';
        previewState.textContent = resp.currentActivity.state || '';
        previewState.className = 'preview-state';
        const diff = resp.activeState?.materialDiff;
        if (typeof diff === 'number') {
          if (diff < 0) previewState.classList.add('losing');
          else if (diff === 0) previewState.classList.add('neutral');
        }
      } else {
        renderActiveStateFallback(resp);
      }
    });
    return;
  }

  try {
    const res = await fetch(`${BRIDGE_URL}/health`);
    const data = await res.json();
    setBadge(bridgeStatus, l.online, 'ok');

    if (!data.hasClientId) {
      setBadge(discordStatus, l.missingClientId, 'warn');
    } else if (data.discordConnected) {
      setBadge(discordStatus, l.connected, 'ok');
    } else {
      setBadge(discordStatus, l.waitingDiscord, 'warn');
    }

    if (data.currentActivity) {
      previewSite.textContent = data.currentPayload?.siteName || data.currentPayload?.site || 'Chess';
      previewDetails.textContent = data.currentActivity.details || '';
      previewState.textContent = data.currentActivity.state || '';
      previewState.className = 'preview-state';
      const diff = data.currentPayload?.materialDiff;
      if (typeof diff === 'number') {
        if (diff < 0) previewState.classList.add('losing');
        else if (diff === 0) previewState.classList.add('neutral');
      }
      return;
    }
  } catch {
    setBadge(bridgeStatus, l.offlineService, 'err');
    setBadge(discordStatus, l.offlineDisconnected, 'err');
  }

  chrome.runtime.sendMessage({ type: 'GET_STATUS' }, renderActiveStateFallback);
}

enabledToggle.addEventListener('change', saveSettings);
modeSelect.addEventListener('change', saveSettings);
langSelect.addEventListener('change', saveSettings);
opponentToggle.addEventListener('change', saveSettings);
saveTokenBtn.addEventListener('click', saveSettings);

loadSettings().then(() => {
  refreshStatus();
  setInterval(refreshStatus, 2000);
});
