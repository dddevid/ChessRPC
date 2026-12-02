import test from 'node:test';
import assert from 'node:assert/strict';
import { buildDiscordActivity, formatMaterialStatus } from '../server/formatter.js';

test('formatMaterialStatus formats positive, negative, and zero material diffs in IT', () => {
  assert.equal(formatMaterialStatus(1, 'it'), 'In vantaggio (+1)');
  assert.equal(formatMaterialStatus(5, 'it'), 'In vantaggio (+5)');
  assert.equal(formatMaterialStatus(-1, 'it'), 'In svantaggio (-1)');
  assert.equal(formatMaterialStatus(-3, 'it'), 'In svantaggio (-3)');
  assert.equal(formatMaterialStatus(0, 'it'), 'Pari (0)');
  assert.equal(formatMaterialStatus(null, 'it'), null);
});

test('formatMaterialStatus formats positive, negative, and zero material diffs in EN', () => {
  assert.equal(formatMaterialStatus(2, 'en'), 'Winning (+2)');
  assert.equal(formatMaterialStatus(-4, 'en'), 'Losing (-4)');
  assert.equal(formatMaterialStatus(0, 'en'), 'Equal (0)');
});

test('buildDiscordActivity formats playing state with opponent and +1 material advantage', () => {
  const activity = buildDiscordActivity({
    site: 'lichess',
    activity: 'playing',
    mode: 'blitz',
    opponent: 'MagnusCarlsen',
    opponentRating: '2850',
    playerColor: 'white',
    materialDiff: 1,
    url: 'https://lichess.org/abcdefgh',
    startedAt: 1700000000000,
    lang: 'it',
  });

  assert.equal(activity.details, 'Blitz • In partita vs MagnusCarlsen (2850)');
  assert.equal(activity.state, 'In vantaggio (+1) | Bianco');
  assert.equal(activity.largeImageKey, 'https://raw.githubusercontent.com/lichess-org/lila/master/public/apple-touch-icon.png');
  assert.equal(activity.smallImageKey, 'https://images.chesscomfiles.com/chess-themes/pieces/neo/150/wk.png');
  assert.equal(activity.startTimestamp, 1700000000000);
  assert.equal(activity.buttons[0].url, 'https://lichess.org/abcdefgh');
});

test('buildDiscordActivity formats playing state when losing (-3)', () => {
  const activity = buildDiscordActivity({
    site: 'chesscom',
    activity: 'playing',
    mode: 'rapid',
    opponent: 'Hikaru',
    playerColor: 'black',
    materialDiff: -3,
    lang: 'it',
  });

  assert.equal(activity.details, 'Rapid • In partita vs Hikaru');
  assert.equal(activity.state, 'In svantaggio (-3) | Nero');
  assert.equal(activity.largeImageKey, 'https://www.chess.com/bundles/web/favicons/android-chrome-512x512.png');
  assert.equal(activity.smallImageKey, 'https://images.chesscomfiles.com/chess-themes/pieces/neo/150/bk.png');
});

test('buildDiscordActivity formats spectating state', () => {
  const activity = buildDiscordActivity({
    site: 'lichess',
    activity: 'spectating',
    mode: 'bullet',
    whitePlayer: 'PlayerA',
    blackPlayer: 'PlayerB',
    perspective: 'white',
    materialDiff: 2,
    lang: 'it',
  });

  assert.equal(activity.details, 'Bullet • Spectate: PlayerA vs PlayerB');
  assert.equal(activity.state, 'Bianco: In vantaggio (+2)');
  assert.equal(activity.smallImageKey, 'https://images.chesscomfiles.com/chess-themes/pieces/neo/150/wq.png');
});

test('buildDiscordActivity formats puzzles and browsing', () => {
  const puzzles = buildDiscordActivity({
    site: 'chesscom',
    activity: 'puzzles',
    rating: '2100',
    lang: 'it',
  });
  assert.equal(puzzles.details, 'Risolvendo Puzzle');
  assert.equal(puzzles.state, 'Rating: 2100');

  const browsing = buildDiscordActivity({
    site: 'pychess',
    activity: 'browsing',
    lang: 'it',
  });
  assert.equal(browsing.details, 'Navigando su PyChess');
  assert.equal(browsing.state, 'PyChess');
});
