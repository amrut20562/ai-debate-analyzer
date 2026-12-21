const test = require('node:test');
const assert = require('node:assert/strict');
const { createServer } = require('./server');

test('configuration is required', () => {
    assert.throws(() => createServer({}), /AGORA_APP_CERTIFICATE/);
});

test('only valid requests mint tokens with matching one-day privileges', async t => {
    const calls = [];
    const server = createServer({
        AGORA_APP_ID: 'a'.repeat(32), AGORA_APP_CERTIFICATE: 'b'.repeat(32)
    }, {
        buildTokenWithUid(...args) { calls.push(args); return 'example'; }
    }).listen(0, '127.0.0.1');
    t.after(() => server.close());
    await new Promise(resolve => server.once('listening', resolve));
    const send = uid => fetch('http://127.0.0.1:' + server.address().port + '/generate-token', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ uid, channelName: 'discussion' })
    });
    assert.equal((await send(-1)).status, 400);
    assert.equal((await send(42)).status, 200);
    assert.equal(calls.length, 1);
    assert.deepEqual(calls[0].slice(-2), [86400, 86400]);
});
