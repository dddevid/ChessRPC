import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { Client } from '@xhayper/discord-rpc';
import { buildDiscordActivity } from './formatter.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT_DIR = path.resolve(__dirname, '..');
const CONFIG_PATH = path.join(ROOT_DIR, 'config.json');

function loadConfig() {
  let fileConfig = {};
  try {
    fileConfig = JSON.parse(fs.readFileSync(CONFIG_PATH, 'utf8'));
  } catch (err) {
    console.warn('[ChessRPC] Could not read config.json, using defaults:', err.message);
  }

  const cliClientId = process.argv.find((arg) => arg.startsWith('--client-id='))?.split('=')[1];
  return {
    clientId: process.env.DISCORD_CLIENT_ID || cliClientId || fileConfig.clientId || '',
    port: Number(process.env.CHESS_RPC_PORT || fileConfig.port || 48291),
    staleTimeoutMs: Number(fileConfig.staleTimeoutMs || 20000),
    language: fileConfig.language || 'it',
    showButtons: fileConfig.showButtons !== false,
  };
}

const config = loadConfig();

let rpcClient = null;
let discordConnected = false;
let connecting = false;
let lastPayload = null;
let lastActivity = null;
let lastActivityHash = '';
let lastSeenAt = 0;

function log(msg) {
  const ts = new Date().toLocaleTimeString('it-IT', { hour12: false });
  const line = `[${ts}] ${msg}`;
  console.log(line);
  try {
    const localAppData = process.env.LOCALAPPDATA;
    if (localAppData) {
      const logDir = path.join(localAppData, 'ChessRPC');
      fs.mkdirSync(logDir, { recursive: true });
      fs.appendFileSync(path.join(logDir, 'chess-rpc.log'), `${line}\n`, 'utf8');
    }
  } catch {

  }
}

async function connectDiscord() {
  if (!config.clientId) {
    return;
  }
  if (connecting || discordConnected) {
    return;
  }

  connecting = true;
  try {
    const client = new Client({ clientId: config.clientId });

    client.on('ready', () => {
      discordConnected = true;
      connecting = false;
      log(`Connesso a Discord come ${client.user?.username || 'Utente'}`);
      if (lastActivity) {
        applyActivity(lastActivity);
      }
    });

    client.on('disconnected', () => {
      if (discordConnected) {
        log('Disconnesso da Discord. Riconnessione automatica in corso...');
      }
      discordConnected = false;
      connecting = false;
      rpcClient = null;
    });

    rpcClient = client;
    await client.login();
  } catch (err) {
    discordConnected = false;
    connecting = false;
    rpcClient = null;
    log(`Discord non trovato o errore IPC (${err.message}). Riprovo tra 10s...`);
  }
}

async function applyActivity(activity) {
  if (!discordConnected || !rpcClient?.user) return;
  try {
    await rpcClient.user.setActivity(activity);
  } catch (err) {
    log(`Errore setActivity: ${err.message}`);
  }
}

async function clearActivity() {
  lastPayload = null;
  lastActivity = null;
  lastActivityHash = '';
  lastSeenAt = 0;
  if (!discordConnected || !rpcClient?.user) return;
  try {
    await rpcClient.user.clearActivity();
    log('Rich Presence rimosso.');
  } catch (err) {
    log(`Errore clearActivity: ${err.message}`);
  }
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let body = '';
    req.on('data', (chunk) => {
      body += chunk;
      if (body.length > 64 * 1024) {
        reject(new Error('Payload too large'));
      }
    });
    req.on('end', () => {
      if (!body) return resolve({});
      try {
        resolve(JSON.parse(body));
      } catch {
        reject(new Error('Invalid JSON'));
      }
    });
    req.on('error', reject);
  });
}

function sendJson(res, status, data) {
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type',
  });
  res.end(JSON.stringify(data));
}

const server = http.createServer(async (req, res) => {
  if (req.method === 'OPTIONS') {
    res.writeHead(204, {
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type',
    });
    return res.end();
  }

  const url = new URL(req.url || '/', `http://127.0.0.1:${config.port}`);

  if (req.method === 'GET' && url.pathname === '/health') {
    return sendJson(res, 200, {
      ok: true,
      hasClientId: Boolean(config.clientId),
      discordConnected,
      lastSeenAt,
      currentPayload: lastPayload,
      currentActivity: lastActivity,
    });
  }

  if (req.method === 'POST' && url.pathname === '/presence') {
    try {
      const payload = await readJsonBody(req);
      if (!payload || !payload.site || !payload.activity) {
        return sendJson(res, 400, { ok: false, error: 'Missing site or activity' });
      }

      lastPayload = payload;
      lastSeenAt = Date.now();

      const activity = buildDiscordActivity(payload, {
        language: payload.lang || config.language,
        showButtons: config.showButtons,
      });

      const hash = JSON.stringify({
        details: activity.details,
        state: activity.state,
        largeImageKey: activity.largeImageKey,
        smallImageKey: activity.smallImageKey,
        startTimestamp: activity.startTimestamp,
      });

      lastActivity = activity;

      if (hash !== lastActivityHash) {
        lastActivityHash = hash;
        log(`[${payload.site}] ${activity.details} — ${activity.state}`);
        await applyActivity(activity);
      }

      return sendJson(res, 200, { ok: true, discordConnected, activity });
    } catch (err) {
      return sendJson(res, 400, { ok: false, error: err.message });
    }
  }

  if (req.method === 'POST' && url.pathname === '/clear') {
    await clearActivity();
    return sendJson(res, 200, { ok: true });
  }

  return sendJson(res, 404, { ok: false, error: 'Not found' });
});

server.on('error', (err) => {
  if (err && err.code === 'EADDRINUSE') {
    log(`Porta ${config.port} già in uso: ChessRPC è già in esecuzione.`);
    process.exit(0);
  }
  log(`Errore server HTTP: ${err.message}`);
  process.exit(1);
});

server.listen(config.port, '127.0.0.1', () => {
  log(`ChessRPC Bridge avviato su http://127.0.0.1:${config.port}`);
  if (!config.clientId) {
    log('ATTENZIONE: "clientId" non impostato in config.json!');
    log('Crea un\'app su https://discord.com/developers/applications, copia l\'Application ID e incollalo in config.json.');
    log('Il bridge funziona comunque in modalita\' anteprima locale finche\' non imposti il clientId.');
  } else {
    connectDiscord();
  }
});

setInterval(() => {
  if (config.clientId && !discordConnected && !connecting) {
    connectDiscord();
  }
}, 10000);

setInterval(() => {
  if (lastSeenAt > 0 && Date.now() - lastSeenAt > config.staleTimeoutMs) {
    log('Nessun aggiornamento recente dal browser: rimuovo Rich Presence.');
    clearActivity();
  }
}, 5000);

process.on('SIGINT', async () => {
  await clearActivity();
  process.exit(0);
});
