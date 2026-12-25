import React, { useState, useEffect, useCallback } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion';
import { Mail, Lock, User, Eye, EyeOff, Github, Fingerprint, KeyRound, ShieldCheck, HardDrive, Share2 } from '@/lib/icon-map';
import { useAuth } from '@/contexts/AuthContext';
import { useToast } from '@/hooks/use-toast';
import { supabase } from '@/integrations/supabase/client';
import { securityService } from '@/services/security-service';
import { INKModal } from '@/components/INKModal';
import { useINK } from '@/hooks/useINK';
import { isPasskeyAvailable, authenticateWithPasskey } from '@/lib/webauthn';
import { rewrapMasterKey } from '@/lib/master-key-rewrap';
import { masterFromRecoveryPhrase } from '@/lib/zk/recovery-master';
import { setV4Master } from '@/lib/e2e-v4-session';
import { getOAuthRedirectUrl, getPasswordRecoveryRedirectUrl } from '@/lib/appLinks';
import { getClientIp } from '@/lib/clientIp';
import { emitSignal } from '@/lib/api';
import SquidLogo from '@/components/ui/SquidLogo';
import { useShake } from '@/hooks/use-shake';
import {
  AppShell, Ico, useDocTitle,
} from '@/components/custom/squid-app';
import {
  PREMIUM_CSS,
  PremiumButton,
  PremiumDivider,
  PremiumField,
  PremiumPanel,
  PremiumSegmented,
  DiscordMark,
  GoogleMark,
} from '@/components/premium/premium-ui';

/* Same glass-segment vocabulary as EnterpriseSidebar. */
const THUMB = { type: 'spring' as const, stiffness: 380, damping: 21, mass: 0.8 };
const TAP = { type: 'spring' as const, stiffness: 600, damping: 16 };

const AUTH_CSS = `
/* Auth stage. Deliberately not the marketing page: one glass sheet on the
   dashboard's near-black, a single aside that explains the product, and
   nothing that competes with the form. */
.ax-root{position:relative;min-height:100vh;background:var(--p-bg,#090b0a);overflow-x:hidden}
.ax-root::before{content:"";position:absolute;inset:0;pointer-events:none;z-index:0;
  background:radial-gradient(58% 42% at 78% -14%,rgba(232,231,225,.055),transparent 72%),
             radial-gradient(46% 38% at -6% 104%,rgba(134,195,161,.045),transparent 74%)}

.ax-top{position:absolute;top:0;left:0;right:0;z-index:2;display:flex;align-items:center;
  justify-content:space-between;gap:16px;padding:24px 32px}
.ax-brand{display:inline-flex;align-items:center;gap:9px;color:var(--p-text);text-decoration:none;
  font-size:13.5px;font-weight:550;letter-spacing:-.02em}
.ax-nav{display:flex;align-items:center;gap:2px}
.ax-nav-link{display:inline-flex;align-items:center;min-height:32px;padding:0 11px;border-radius:9px;
  color:var(--p-mute);text-decoration:none;font-size:12.5px;transition:color .18s,background .18s}
.ax-nav-link:hover{color:var(--p-text);background:rgba(232,231,225,.05)}

.ax-main{position:relative;z-index:1;min-height:100vh;display:grid;place-items:center;
  padding:104px 32px 60px}
.ax-split{width:100%;max-width:1010px;display:grid;grid-template-columns:minmax(0,1fr) 420px;
  gap:76px;align-items:center}

.ax-aside{display:flex;flex-direction:column;gap:24px;min-width:0}
.ax-aside-h{margin:0;font-size:clamp(30px,3.2vw,42px);font-weight:300;letter-spacing:-.035em;
  line-height:1.07;color:var(--p-text);text-wrap:balance}
.ax-aside-p{margin:0;max-width:36ch;font-size:13.5px;line-height:1.68;color:var(--p-mute)}
.ax-points{list-style:none;margin:2px 0 0;padding:0;display:flex;flex-direction:column}
.ax-point{display:grid;grid-template-columns:26px minmax(0,1fr);gap:13px;padding:15px 0;
  border-top:1px solid var(--p-line)}
.ax-point:last-child{border-bottom:1px solid var(--p-line)}
.ax-point-ico{display:grid;place-items:center;width:26px;height:26px;border-radius:8px;
  border:1px solid var(--p-line-2);background:rgba(232,231,225,.035);color:var(--p-text-2)}
.ax-point-t{margin:0;font-size:13px;font-weight:500;color:var(--p-text);letter-spacing:-.006em}
.ax-point-d{margin:3px 0 0;font-size:12.5px;line-height:1.55;color:var(--p-dim)}
.ax-aside-f{margin:0;font-size:10.5px;letter-spacing:.1em;text-transform:uppercase;color:var(--p-dim)}

/* No boxes: the form sits on the page, tabs are underline, providers are
   bare icons, the passkey is a text action. One hairline is the only frame. */
.ax-card .prem-panel{border:0;background:transparent;box-shadow:none;padding:0;border-radius:0}
html.sq-app-root .prem.ax-root .ax-card .prem-seg{background:none!important;border:0!important;
  border-bottom:1px solid var(--p-line)!important;border-radius:0!important;padding:0!important;gap:26px}
/* the app's clean-mode focus glow is the overlay this page should not have */
:root[data-sq-clean="on"] .prem :is(input, textarea, select):focus-visible{box-shadow:none!important;outline:none!important}
.ax-card .prem-seg-item{height:40px;border-radius:0;justify-content:flex-start;font-size:13px}
.ax-card .prem-seg-thumb{background:transparent;box-shadow:none;border-radius:0;
  border-bottom:1px solid rgba(232,231,225,.8);bottom:-1px;inset:auto 0 -1px 0}
.ax-card .prem-oauth-btn{border:0;background:transparent;height:40px;width:40px;justify-self:start;
  color:var(--p-dim);border-radius:8px}
.ax-card .prem-oauth-btn:hover{background:rgba(232,231,225,.05);color:var(--p-text)}
.ax-card .prem-oauth{grid-auto-columns:40px;justify-content:start;gap:4px}
.ax-card .prem-oauth-btn svg{width:17px;height:17px}
.ax-passkey{border:0;background:transparent;justify-content:flex-start;padding:0;width:auto;
  margin-top:18px;color:var(--p-mute);font-size:12.5px;min-height:24px}
.ax-passkey:hover:not(:disabled){background:transparent;color:var(--p-text)}
.ax-points{gap:0}
.ax-point{border:0;padding:12px 0;grid-template-columns:minmax(0,1fr);gap:0}
.ax-point-ico{display:none}
.ax-point-d{margin-top:2px}

.ax-card{width:100%;max-width:420px;justify-self:end;min-width:0}
.ax-card-head{display:flex;flex-direction:column;gap:6px;margin-bottom:22px}
.ax-card-foot{display:flex;align-items:center;justify-content:space-between;gap:12px;margin-top:20px}
.ax-form{display:flex;flex-direction:column;gap:15px;margin-top:18px}
.ax-row{display:flex;align-items:center;justify-content:space-between;gap:12px}
.ax-row-end{display:flex;justify-content:flex-end;margin-top:-4px}
.ax-gap{display:flex;flex-direction:column;gap:16px}
.ax-gap-sm{display:flex;flex-direction:column;gap:12px}

.ax-passkey{display:flex;align-items:center;justify-content:center;gap:9px;width:100%;min-height:44px;
  margin-top:16px;border:1px solid rgba(232,231,225,.1);border-radius:12px;
  background:rgba(232,231,225,.03);color:var(--p-text-2);font:inherit;font-size:12.5px;
  cursor:pointer;transition:background .16s,border-color .16s,color .16s}
.ax-passkey:hover:not(:disabled){background:rgba(232,231,225,.07);border-color:rgba(232,231,225,.2);color:var(--p-text)}
.ax-passkey:disabled{cursor:default;color:var(--p-dim)}
.ax-breathe{animation:ax-breathe 1.7s ease-in-out infinite}
@keyframes ax-breathe{0%,100%{opacity:.35}50%{opacity:1}}

.ax-legal{margin:16px 0 0;text-align:center;font-size:11px;color:var(--p-dim)}
.ax-legal a{color:var(--p-mute);text-decoration:none;transition:color .16s}
.ax-legal a:hover{color:var(--p-text)}

@media(max-width:960px){
  .ax-split{grid-template-columns:minmax(0,1fr);justify-items:center;max-width:420px;gap:0}
  .ax-aside{display:none}
  .ax-card{justify-self:center}
}
@media(max-width:560px){
  .ax-top{padding:18px}
  .ax-main{padding:80px 16px 40px}
  .ax-card .prem-panel{padding:22px}
}
`;

const AX_POINTS = [
  { icon: ShieldCheck, t: 'Zero-knowledge vault', d: 'Files are sealed on your device. We hold ciphertext, never the key.' },
  { icon: HardDrive, t: 'Unlimited storage', d: 'No tiers, no caps, no quiet upgrade prompt when you fill a drive.' },
  { icon: Share2, t: 'Encrypted sharing', d: 'Links expire. Recipients decrypt in the browser, not on our servers.' },
] as const;

const Auth = () => {
  const reduce = !!useReducedMotion();
  const { trigger: shake, shakeClass } = useShake();
  const [isLogin, setIsLogin] = useState(true);
  const [isLoading, setIsLoading] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [showForgotPassword, setShowForgotPassword] = useState(false);
  const [resetEmailSent, setResetEmailSent] = useState(false);
  const [isPasswordReset, setIsPasswordReset] = useState(false);
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [recoveryPhrase, setRecoveryPhrase] = useState('');
  const [passkeyAvailable, setPasskeyAvailable] = useState(false);
  const [passkeyLoading, setPasskeyLoading] = useState(false);
  const [passkeySuccess, setPasskeySuccess] = useState(false);

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [name, setName] = useState('');

  const navigate = useNavigate();
  const { toast } = useToast();
  const { signIn, signUp, user } = useAuth();
  const [searchParams] = useSearchParams();
  const { isOpen: isINKOpen, closeINK } = useINK();

  const getRedirectTarget = useCallback(() => {
    const nextParam = searchParams.get('next') || localStorage.getItem('squid_auth_next');
    if (nextParam && nextParam.startsWith('/')) return nextParam;
    return '/dashboard';
  }, [searchParams]);

  useEffect(() => {
    const nextParam = searchParams.get('next');
    if (nextParam) localStorage.setItem('squid_auth_next', nextParam);
  }, [searchParams]);

  useEffect(() => {
    if (searchParams.get('tab') === 'signup') {
      setIsLogin(false);
    }
  }, [searchParams]);

  useEffect(() => {
    if (user) {
      const target = getRedirectTarget();
      localStorage.removeItem('squid_auth_next');
      navigate(target);
    }
  }, [getRedirectTarget, navigate, user]);

  useEffect(() => {
    isPasskeyAvailable().then(setPasskeyAvailable);
  }, []);

  useEffect(() => {
    const accessToken = searchParams.get('access_token');
    const refreshToken = searchParams.get('refresh_token');
    const type = searchParams.get('type');

    if (type === 'recovery' && accessToken && refreshToken) {
      setIsPasswordReset(true);
      setIsLogin(true);
      setShowForgotPassword(false);
    }
  }, [searchParams]);

  const checkPasswordStrength = (pass: string) => {
    if (!pass) return 0;
    let score = 0;
    if (pass.length >= 8) score += 1;
    if (pass.length >= 12) score += 1;
    if (/[A-Z]/.test(pass)) score += 1;
    if (/[0-9]/.test(pass)) score += 1;
    if (/[^A-Za-z0-9]/.test(pass)) score += 1;
    return Math.min(score, 5);
  };

  const handlePasswordReset = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newPassword || !confirmPassword) {
      toast({ title: 'Missing information', description: 'Please fill in both password fields', variant: 'destructive' });
      return;
    }
    if (newPassword !== confirmPassword) {
      toast({ title: "Passwords don't match", description: 'Please make sure both passwords are identical', variant: 'destructive' });
      return;
    }
    if (newPassword.length < 8) {
      toast({ title: 'Password too short', description: 'Password must be at least 8 characters long', variant: 'destructive' });
      return;
    }

    setIsLoading(true);
    try {
      const { error } = await supabase.auth.updateUser({ password: newPassword });
      if (error) throw error;

      // A password reset changes the KEK that wraps the vault master key.
      // Rewrap the same master from the recovery phrase so files stay readable.
      const { data: { session } } = await supabase.auth.getSession();
      if (session) {
        const resp = await fetch('/api/internal/vault', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${session.access_token}` },
          body: JSON.stringify({ op: 'vault-master-meta' }),
        });
        const meta = await resp.json().catch(() => ({}));
        if (resp.ok && meta?.encrypted_master_key && meta?.kdf_salt) {
          if (!recoveryPhrase.trim()) throw new Error('Enter your vault recovery phrase to keep access to your encrypted files');
          const master = await masterFromRecoveryPhrase(recoveryPhrase);
          const rewrapped = await rewrapMasterKey(null, '', newPassword, master);
          master.fill(0);
          if (!rewrapped.ok || !rewrapped.next) throw new Error('Could not rewrap your vault key');
          const { error: keyError } = await supabase.from('master_keys').update({
            encrypted_master_key: `${rewrapped.next.wrapped}:${rewrapped.next.iv}`,
            kdf_salt: rewrapped.next.salt,
            kdf_iterations: rewrapped.next.iterations,
            key_version: rewrapped.next.version,
            last_rotated: new Date().toISOString(),
          }).eq('user_id', session.user.id).eq('key_version', Number(meta.key_version) || 1);
          if (keyError) throw new Error(keyError.message);
          if (rewrapped.masterRaw) setV4Master(rewrapped.masterRaw);
        }
      }

      void emitSignal({
        type: 'password_changed',
        severity: 'warning',
        title: 'Password changed',
        body: "Your account password was changed. If this wasn't you, contact support immediately.",
        link: '/settings/account',
      });
      toast({ title: 'Password updated', description: 'Your password has been successfully updated.' });
      navigate('/auth', { replace: true });
      setIsPasswordReset(false);
      setNewPassword('');
      setConfirmPassword('');
      setRecoveryPhrase('');
    } catch (error: any) {
      toast({ title: 'Update failed', description: error.message, variant: 'destructive' });
    } finally {
      setIsLoading(false);
    }
  };

  const handleForgotPassword = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!email) {
      toast({ title: 'Email required', description: 'Please enter your email address', variant: 'destructive' });
      return;
    }
    setIsLoading(true);
    try {
      const { error } = await supabase.auth.resetPasswordForEmail(email, {
        redirectTo: getPasswordRecoveryRedirectUrl(),
      });
      if (error) throw error;
      setResetEmailSent(true);
      toast({ title: 'Reset email sent', description: 'Check your email for a password reset link' });
    } catch (error: any) {
      toast({ title: 'Reset failed', description: error.message, variant: 'destructive' });
    } finally {
      setIsLoading(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!email || !password || (!isLogin && !name)) {
      toast({ title: 'Missing information', description: 'Please fill in all required fields', variant: 'destructive' });
      return;
    }
    setIsLoading(true);
    try {
      if (isLogin) {
        await signIn(email, password);
        const target = getRedirectTarget();
        localStorage.removeItem('squid_auth_next');
        navigate(target);
        setTimeout(async () => {
          try { await securityService.trackLogin(true, await getCurrentIP()); } catch {}
        }, 100);
      } else {
        await signUp(email, password, name);
        toast({ title: 'Account created', description: 'Welcome to SquidCloud!' });
      }
    } catch (error: any) {
      shake();
      toast({ title: 'Authentication Failed', description: error?.message || 'Please check your credentials and try again.', variant: 'destructive' });
      if (isLogin) {
        setTimeout(async () => {
          try { await securityService.trackLogin(false, await getCurrentIP()); } catch {}
        }, 100);
      }
    } finally {
      setIsLoading(false);
    }
  };

  const handlePasskeyLogin = async () => {
    try {
      const promise = authenticateWithPasskey(email || undefined);
      setPasskeyLoading(true);
      const result = await promise;
      if (result.emailConfirmation) {
        toast({ title: 'Check your email', description: `Open the sign-in link sent to ${result.email || 'your email'} to finish.` });
      } else if (!result.success) {
        toast({ title: 'Authentication failed', description: 'Please try again or use password', variant: 'destructive' });
      } else {
        setPasskeySuccess(true);
        window.setTimeout(() => setPasskeySuccess(false), 1300);
      }
    } catch (error: any) {
      toast({ title: 'Passkey login failed', description: error.message || 'Please try again', variant: 'destructive' });
    } finally {
      setPasskeyLoading(false);
    }
  };

  const getCurrentIP = async (): Promise<string> => getClientIp();

  const handleOAuthSignIn = async (provider: 'github' | 'google' | 'discord') => {
    try {
      const { error } = await supabase.auth.signInWithOAuth({
        provider,
        options: { redirectTo: getOAuthRedirectUrl() },
      });
      if (error) throw error;
    } catch (error: any) {
      toast({ title: `${provider} sign in failed`, description: error.message, variant: 'destructive' });
    }
  };

  const handleBackToLogin = () => {
    setShowForgotPassword(false);
    setResetEmailSent(false);
    setEmail('');
  };

  const strength = checkPasswordStrength(password);
  const view: 'login' | 'signup' | 'forgot' | 'reset' = isPasswordReset
    ? 'reset'
    : showForgotPassword
      ? 'forgot'
      : isLogin
        ? 'login'
        : 'signup';

  const titles = {
    login: 'Sign in',
    signup: 'Create account',
    forgot: 'Reset password',
    reset: 'New password',
  } as const;

  useDocTitle(titles[view]);

  const strengthTone = (strength || 0) < 2 ? 1 : (strength || 0) < 4 ? 2 : 3;
  const strengthLabel = (strength || 0) < 2 ? 'Weak' : (strength || 0) < 4 ? 'Good' : 'Strong';

  const eyeToggle = (
    <button
      type="button"
      className="ax-eye"
      onClick={() => setShowPassword(!showPassword)}
      aria-label={showPassword ? 'Hide password' : 'Show password'}
      aria-pressed={showPassword}
      tabIndex={-1}
    >
      {showPassword ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
    </button>
  );

  const viewAnim = {
    initial: { opacity: 0 },
    animate: { opacity: 1 },
    exit: { opacity: 0 },
  };

  return (
    <AppShell>
      <style>{PREMIUM_CSS}</style>
      <style>{AUTH_CSS}</style>
      <INKModal isOpen={isINKOpen} onClose={closeINK} />

      <div className="prem ax-root">
        <header className="ax-top">
          <Link to="/" className="ax-brand" aria-label="SquidCloud home">
            <SquidLogo size={18} mono />
            <span>SquidCloud</span>
          </Link>
          <nav className="ax-nav" aria-label="Secondary">
            <Link to="/pricing" className="ax-nav-link">Pricing</Link>
            <Link to="/help/docs" className="ax-nav-link">Docs</Link>
            <Link to="/support" className="ax-nav-link">Support</Link>
          </nav>
        </header>

        <main className="ax-main">
          <div className="ax-split">
            <aside className="ax-aside">
              <p className="prem-eyebrow">Private cloud</p>
              <h1 className="ax-aside-h">Your files.<br />Yours alone.</h1>
              <p className="ax-aside-p">
                Everything is sealed on your device before it moves. Our servers keep ciphertext
                they cannot read — and the key never leaves your hands.
              </p>
              <ul className="ax-points">
                {AX_POINTS.map((point) => {
                  const Glyph = point.icon;
                  return (
                    <li className="ax-point" key={point.t}>
                      <span className="ax-point-ico" aria-hidden="true"><Glyph className="h-3.5 w-3.5" /></span>
                      <span>
                        <p className="ax-point-t">{point.t}</p>
                        <p className="ax-point-d">{point.d}</p>
                      </span>
                    </li>
                  );
                })}
              </ul>
              <p className="ax-aside-f">Open source · self-hostable · never scanned</p>
            </aside>

            <section className="ax-card">
              <PremiumPanel>
                <AnimatePresence mode="wait" initial={false}>
                  {view === 'reset' && (
                    <motion.div key="reset" {...viewAnim} transition={{ duration: reduce ? 0.01 : 0.18 }}>
                      <div className="ax-card-head">
                        <p className="prem-eyebrow">Account recovery</p>
                        <h1 className="prem-h1">Set a new password.</h1>
                        <p className="prem-sub">Your vault key is re-wrapped with this password, so your files stay readable.</p>
                      </div>
                      <form onSubmit={handlePasswordReset} className="ax-form">
                        <PremiumField id="new-password" label="New password" icon={<Lock className="h-4 w-4" />} variant="line"
                          type={showPassword ? 'text' : 'password'} placeholder="At least 8 characters"
                          value={newPassword} onChange={setNewPassword} autoComplete="new-password" autoFocus
                          end={
                            <button type="button" className="prem-eye" onClick={() => setShowPassword(!showPassword)}
                              aria-label={showPassword ? 'Hide password' : 'Show password'} aria-pressed={showPassword}>
                              {showPassword ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                            </button>
                          } />
                        <PremiumField id="confirm-password" label="Confirm password" icon={<Lock className="h-4 w-4" />} variant="line"
                          type={showPassword ? 'text' : 'password'} placeholder="Repeat your password"
                          value={confirmPassword} onChange={setConfirmPassword} autoComplete="new-password" />
                        <PremiumField id="recovery-phrase" label="Vault recovery phrase" icon={<KeyRound className="h-4 w-4" />} variant="line"
                          type="password" placeholder="24 words" mono
                          hint="Required to keep access to files encrypted under the old key."
                          value={recoveryPhrase} onChange={setRecoveryPhrase} autoComplete="off" />
                        <PremiumButton type="submit" size="lg" full loading={isLoading}>Update password</PremiumButton>
                      </form>
                    </motion.div>
                  )}

                  {view === 'forgot' && (
                    <motion.div key="forgot" {...viewAnim} transition={{ duration: reduce ? 0.01 : 0.18 }}>
                      <button type="button" className="prem-text-btn" onClick={handleBackToLogin} style={{ marginBottom: 14 }}>
                        <Ico.ArrowLeft size={13} /> Back to sign in
                      </button>
                      <div className="ax-card-head">
                        <p className="prem-eyebrow">Password reset</p>
                        <h1 className="prem-h1">Reset password.</h1>
                        <p className="prem-sub">We’ll email you a link to set a new password.</p>
                      </div>
                      {!resetEmailSent ? (
                        <form onSubmit={handleForgotPassword} className="ax-form">
                          <PremiumField id="reset-email" label="Email" icon={<Mail className="h-4 w-4" />} variant="line"
                            type="email" placeholder="you@example.com" value={email} onChange={setEmail}
                            autoComplete="email" autoFocus />
                          <PremiumButton type="submit" size="lg" full loading={isLoading}>Send reset link</PremiumButton>
                        </form>
                      ) : (
                        <div className="ax-gap" style={{ marginTop: 18 }}>
                          <div className="prem-banner prem-banner-ok">
                            <ShieldCheck className="h-4 w-4" />
                            <span>Reset link sent{email ? <> to <b>{email}</b></> : null}. It expires in one hour.</span>
                          </div>
                          <PremiumButton variant="glass" size="lg" full onClick={handleBackToLogin}>Return to sign in</PremiumButton>
                        </div>
                      )}
                    </motion.div>
                  )}

                  {(view === 'login' || view === 'signup') && (
                    <motion.div key="auth" {...viewAnim} transition={{ duration: reduce ? 0.01 : 0.18 }}>
                      <div className="ax-card-head">
                        <p className="prem-eyebrow">{isLogin ? 'Sign in' : 'Create account'}</p>
                        <h1 className="prem-h1">{isLogin ? 'Welcome back.' : 'Start your vault.'}</h1>
                        <p className="prem-sub">
                          {isLogin
                            ? 'Pick up where you left off. Nothing is ever decrypted on our side.'
                            : 'Unlimited storage, zero-knowledge encryption, no card required.'}
                        </p>
                      </div>

                      <PremiumSegmented
                        layoutId="ax-mode-thumb"
                        ariaLabel="Authentication mode"
                        value={isLogin ? 'login' : 'signup'}
                        onChange={(mode) => {
                          const next = mode === 'login';
                          if (next === isLogin) return;
                          setIsLogin(next);
                          setPassword('');
                          setShowPassword(false);
                        }}
                        items={[
                          { value: 'login', label: 'Sign in' },
                          { value: 'signup', label: 'Create account' },
                        ]}
                      />

                      {isLogin && passkeyAvailable && (
                        <button type="button" className="ax-passkey" onClick={handlePasskeyLogin} disabled={passkeyLoading}>
                          <Fingerprint className={passkeyLoading ? 'ax-breathe' : ''} style={{ width: 16, height: 16 }} />
                          {passkeyLoading ? 'Waiting for your device…' : 'Use a passkey instead'}
                        </button>
                      )}

                      <form onSubmit={handleSubmit} className="ax-form">
                        <AnimatePresence initial={false}>
                          {!isLogin && (
                            <motion.div key="name-field"
                              initial={reduce ? { opacity: 0 } : { opacity: 0, height: 0 }}
                              animate={{ opacity: 1, height: 'auto' }}
                              exit={reduce ? { opacity: 0 } : { opacity: 0, height: 0 }}
                              transition={{ duration: reduce ? 0.01 : 0.22, ease: [0.2, 0.8, 0.2, 1] }}
                              style={{ overflow: 'hidden' }}>
                              <PremiumField id="name" label="Full name" icon={<User className="h-4 w-4" />} variant="line"
                                placeholder="Ada Lovelace" value={name} onChange={setName} autoComplete="name" autoFocus={!isLogin} />
                            </motion.div>
                          )}
                        </AnimatePresence>

                        <PremiumField id="email" label="Email" icon={<Mail className="h-4 w-4" />} variant="line"
                          type="email" placeholder="you@example.com" value={email} onChange={setEmail}
                          autoComplete={isLogin ? 'username' : 'email'} autoFocus={isLogin} />

                        <div className={shakeClass}>
                          <PremiumField id="password" label="Password" icon={<Lock className="h-4 w-4" />} variant="line"
                            type={showPassword ? 'text' : 'password'} placeholder={isLogin ? 'Your password' : 'At least 8 characters'}
                            value={password} onChange={setPassword}
                            autoComplete={isLogin ? 'current-password' : 'new-password'}
                            end={
                              <button type="button" className="prem-eye" onClick={() => setShowPassword(!showPassword)}
                                aria-label={showPassword ? 'Hide password' : 'Show password'} aria-pressed={showPassword}>
                                {showPassword ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                              </button>
                            } />
                          {isLogin ? (
                            <div className="ax-row-end">
                              <button type="button" className="prem-text-btn" onClick={() => setShowForgotPassword(true)}>
                                Forgot password?
                              </button>
                            </div>
                          ) : password ? (
                            <div className="prem-strength" aria-live="polite">
                              <div className="prem-strength-bars">
                                {[1, 2, 3, 4, 5].map((i) => <i key={i} className={i <= (strength || 0) ? 'on' : ''} />)}
                              </div>
                              <span className="prem-strength-label">{strengthLabel}</span>
                            </div>
                          ) : null}
                        </div>

                        <PremiumButton type="submit" size="lg" full loading={isLoading}>
                          {isLogin ? 'Sign in' : 'Create account'}
                        </PremiumButton>
                      </form>

                      <div style={{ marginTop: 20 }}>
                        <PremiumDivider>or continue with</PremiumDivider>
                      </div>

                      <div className="prem-oauth" style={{ marginTop: 14 }} aria-label="Continue with a provider">
                        <button type="button" className="prem-oauth-btn" onClick={() => handleOAuthSignIn('github')} aria-label="Continue with GitHub" title="GitHub">
                          <Github className="h-4 w-4" />
                        </button>
                        <button type="button" className="prem-oauth-btn" onClick={() => handleOAuthSignIn('google')} aria-label="Continue with Google" title="Google">
                          <GoogleMark />
                        </button>
                        <button type="button" className="prem-oauth-btn" onClick={() => handleOAuthSignIn('discord')} aria-label="Continue with Discord" title="Discord">
                          <DiscordMark />
                        </button>
                      </div>

                      <p className="ax-legal">
                        By continuing you agree to our <Link to="/terms">Terms</Link> and <Link to="/privacy">Privacy Policy</Link>.
                      </p>
                    </motion.div>
                  )}
                </AnimatePresence>
              </PremiumPanel>
            </section>
          </div>
        </main>
      </div>
    </AppShell>
  );
};

export default Auth;
