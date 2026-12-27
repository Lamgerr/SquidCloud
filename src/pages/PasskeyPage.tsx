import { useEffect, useState } from 'react';
import { supabase } from '@/integrations/supabase/client';
import { authenticateWithPasskey, registerPasskey, isPasskeyAvailable } from '@/lib/webauthn';
import { PixelMark } from './Index';

/**
 * Passkey bridge page for the native apps.
 *
 * Android Credential Manager assertions carry an
 * `android:apk-key-hash:` origin, but the passkey-auth verifier only
 * accepts `https://squidcloud.vercel.app` (supabase/functions/passkey-auth).
 * Running the ceremony here — in the browser, where the origin matches —
 * is the same flow the TS site uses for web passkey sign-in. On success
 * the session tokens are handed back to the app via the
 * `live.squidcloud.app://auth` deep link (implicit-flow fragment, which
 * the native shell already exchanges via /auth/v1/user).
 *
 * Modes: ?mode=login&email=… (default) and ?mode=register (session
 * arrives in the URL fragment and is picked up by supabase-js's
 * detectSessionInUrl).
 */

const CSS = `
.pk-root{min-height:100vh;background:#000;color:#F4F4F2;display:grid;place-items:center;padding:24px;font-family:Lato,system-ui,sans-serif}
.pk-card{width:100%;max-width:400px;text-align:center}
.pk-title{font-size:28px;font-weight:700;margin:18px 0 10px}
.pk-sub{color:#8F9491;font-size:15px;line-height:1.5}
.pk-btn{display:inline-block;margin-top:26px;height:58px;padding:0 34px;border-radius:99px;background:#A6CBAC;color:#0c0d0c;font-weight:700;font-size:15px;border:0;cursor:pointer}
.pk-btn:disabled{opacity:.45;cursor:default}
.pk-spin{width:36px;height:36px;margin:0 auto}
`;

type Status = 'idle' | 'working' | 'mail' | 'error' | 'unsupported';

export default function PasskeyPage() {
  const params = new URLSearchParams(window.location.search);
  const mode = params.get('mode') === 'register' ? 'register' : 'login';
  const email = params.get('email') || undefined;
  const [status, setStatus] = useState<Status>('idle');
  const [message, setMessage] = useState('');

  useEffect(() => {
    isPasskeyAvailable().then((ok) => {
      if (!ok) {
        setStatus('unsupported');
        setMessage(mode === 'register'
          ? 'Passkeys are not available on this device.'
          : 'Passkey sign-in isn’t available on this device yet.');
      }
    });
  }, [mode]);

  const fail = (m: string) => {
    setStatus('error');
    setMessage(m);
  };

  const run = async () => {
    setStatus('working');
    try {
      if (mode === 'register') {
        // Session was delivered in the URL fragment (native → browser).
        const { data: { user } } = await supabase.auth.getUser();
        if (!user) {
          fail('Sign-in required. Open this page from SquidCloud onboarding.');
          return;
        }
        const result = await registerPasskey(user.id, user.email || '');
        if (!result) {
          fail('Passkey registration was cancelled or failed.');
          return;
        }
        window.location.href = 'live.squidcloud.app://auth?passkey_registered=1';
        return;
      }

      const result = await authenticateWithPasskey(email);
      if (result.emailConfirmation) {
        setStatus('mail');
        setMessage(`Check your email — open the sign-in link sent to ${result.email || email || 'your email'} to finish.`);
        return;
      }
      const session = result.session;
      if (!result.success || !session?.access_token) {
        fail('Passkey login failed — please try again or use password');
        return;
      }
      window.location.href =
        `live.squidcloud.app://auth#access_token=${session.access_token}` +
        `&refresh_token=${session.refresh_token}&type=passkey`;
    } catch (e: any) {
      fail(e?.message || 'Passkey failed. Please try again.');
    }
  };

  return (
    <div className="pk-root">
      <style>{CSS}</style>
      <div className="pk-card">
        <PixelMark size={44} />
        <h1 className="pk-title">{mode === 'register' ? 'Register a passkey' : 'Sign in with passkey'}</h1>
        <p className="pk-sub">
          {status === 'mail' || status === 'error' || status === 'unsupported'
            ? message
            : mode === 'register'
              ? 'SquidCloud will ask your device to create a passkey for your account.'
              : 'SquidCloud will ask your device to verify it’s you.'}
        </p>
        {status === 'idle' && (
          <button type="button" className="pk-btn" onClick={run}>
            Continue with passkey
          </button>
        )}
        {status === 'working' && <p className="pk-sub">Waiting for your device…</p>}
      </div>
    </div>
  );
}
