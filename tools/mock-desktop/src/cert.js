'use strict';
// The self-signed certificate (SYNC.md section 9): made once with OpenSSL, kept in the state folder, and identified to
// the phone by the SHA-256 of its DER encoding, which goes into the pairing QR code.
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { execFileSync } = require('node:child_process');

const CONFIG = [
  '[req]',
  'distinguished_name = dn',
  'prompt = no',
  'x509_extensions = ext',
  '[dn]',
  'CN = os11-mock-desktop',
  '[ext]',
  'subjectAltName = DNS:localhost',
  '',
].join('\n');

function findOpenSsl() {
  const candidates = [
    'openssl',
    'C:\\Program Files\\Git\\usr\\bin\\openssl.exe',
    'C:\\Program Files\\Git\\mingw64\\bin\\openssl.exe',
  ];
  for (const exe of candidates) {
    try {
      execFileSync(exe, ['version'], { stdio: 'ignore' });
      return exe;
    } catch {
      // try the next one
    }
  }
  throw new Error('OpenSSL was not found. Install it (it comes with Git for Windows) or put openssl on the PATH.');
}

/** @returns {{ key: string, cert: string, fingerprint: string }} fingerprint is lowercase hex, no colons. */
function ensureCertificate(stateDir) {
  const keyFile = path.join(stateDir, 'key.pem');
  const certFile = path.join(stateDir, 'cert.pem');
  if (!fs.existsSync(keyFile) || !fs.existsSync(certFile)) {
    const config = path.join(stateDir, 'openssl.cnf');
    fs.writeFileSync(config, CONFIG);
    execFileSync(
      findOpenSsl(),
      ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-keyout', keyFile, '-out', certFile, '-days', '3650', '-config', config],
      { stdio: 'ignore' },
    );
  }
  const cert = fs.readFileSync(certFile, 'utf8');
  const fingerprint = new crypto.X509Certificate(cert).fingerprint256.replace(/:/g, '').toLowerCase();
  return { key: fs.readFileSync(keyFile, 'utf8'), cert, fingerprint };
}

module.exports = { ensureCertificate };
