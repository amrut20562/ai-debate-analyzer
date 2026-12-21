const express = require('express');
const { RtcTokenBuilder, RtcRole } = require('agora-token');

const lifetime = 24 * 60 * 60;

function createServer({ AGORA_APP_ID, AGORA_APP_CERTIFICATE }, builder = RtcTokenBuilder) {
    if (![AGORA_APP_ID, AGORA_APP_CERTIFICATE].every(value =>
        typeof value === 'string' && /^[a-f0-9]{32}$/i.test(value))) {
        throw new Error('Set AGORA_APP_ID and AGORA_APP_CERTIFICATE before starting the server.');
    }

    const app = express();
    app.use(express.json({ limit: '4kb' }));
    app.get('/', (req, res) => res.json({ status: 'Server is running' }));
    app.post('/generate-token', (req, res) => {
        const { channelName, uid } = req.body || {};
        if (typeof channelName !== 'string' || !channelName.trim() || Buffer.byteLength(channelName) >= 64 ||
                !Number.isInteger(uid) || uid <= 0 || uid > 0xffffffff) {
            return res.status(400).json({ error: 'Provide a channel name and a positive numeric uid.' });
        }
        try {
            // Agora AccessToken2 takes durations for both token and privilege expiry.
            const token = builder.buildTokenWithUid(
                AGORA_APP_ID, AGORA_APP_CERTIFICATE, channelName, uid, RtcRole.PUBLISHER,
                lifetime, lifetime
            );
            if (!token) throw new Error('Empty token');
            res.set('Cache-Control', 'no-store').json({
                token, expiresIn: lifetime, expiresAt: Math.floor(Date.now() / 1000) + lifetime,
                uid, channelName
            });
        } catch {
            res.status(500).json({ error: 'Failed to generate token' });
        }
    });
    return app;
}

if (require.main === module) {
    const port = Number(process.env.PORT || 3000);
    createServer(process.env).listen(port, () => console.log('Agora token server listening on port', port));
}

module.exports = { createServer };
