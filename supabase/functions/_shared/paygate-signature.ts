/* PayGate signs every callback with RSA-SHA256 (PKCS#1 v1.5) over the exact
   URL it requested, and names the key in X-PayGate-Key-Id. Key v1 is the
   service-wide public key published at
   https://paygate.to/docs/paygate_callback_public.pem — see
   paygate-crypto-payment-api-llm.md, "Verifying the callback signature". */

const KEYS: Record<string, string> = {
  v1: `-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAsSTZxO5ze2B2QdkfYUuI
1KgBKcwuKfYq35ktaJFH0m3EfUQhn+6qgTsYHedF/49uFm6UP20tm3/mhwVfcTIa
vdfZhBtcQhyRAa4RDvHlrobZ0y/no99uPqOMLwOCgSRE6LPOpz2hOBM0/p1MX9UV
NiR7XuWDP+JPWEaI0agBK0hEzaEC1foyHv+QgjrM4Mt/1oXl0PDFbP5hVIg6rc7j
q8c4+cyC/iEPWraWnFipBDHA01svSkUoAB8WxlFDwaJ2dh5k1hRlYH2fbZOaGqIh
g1Vxb9qrSEEAZh/PxAtK7NkksvxyPa5eRQpCAyO7LJ2xKOuZ8iFJnI4+iJ76IHRR
TwIDAQAB
-----END PUBLIC KEY-----`,
};

function pemToDer(pem: string): Uint8Array {
  const body = pem.replace(/-----(BEGIN|END) PUBLIC KEY-----/g, "").replace(/\s+/g, "");
  const raw = atob(body);
  const der = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) der[i] = raw.charCodeAt(i);
  return der;
}

export async function verifyWithPem(
  signedUrl: string,
  signatureBase64: string,
  pem: string,
): Promise<boolean> {
  try {
    const key = await crypto.subtle.importKey(
      "spki",
      pemToDer(pem),
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["verify"],
    );
    const raw = atob(signatureBase64.replace(/\s+/g, ""));
    const sig = new Uint8Array(raw.length);
    for (let i = 0; i < raw.length; i++) sig[i] = raw.charCodeAt(i);
    return await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, sig, new TextEncoder().encode(signedUrl));
  } catch {
    return false;
  }
}

export async function verifyPaygateSignature(
  signedUrl: string,
  signatureBase64: string,
  keyId = "v1",
): Promise<boolean> {
  const pem = KEYS[keyId];
  if (!pem) return false;
  return verifyWithPem(signedUrl, signatureBase64, pem);
}
