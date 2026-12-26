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
import { PixelMark } from '@/pages/Index';
import { useShake } from '@/hooks/use-shake';
import {
  AppShell, Ico, useDocTitle,
} from '@/components/custom/squid-app';
import { PREMIUM_CSS, DiscordMark, GoogleMark } from '@/components/premium/premium-ui';

/* Same glass-segment vocabulary as EnterpriseSidebar. */
const THUMB = { type: 'spring' as const, stiffness: 380, damping: 21, mass: 0.8 };
const TAP = { type: 'spring' as const, stiffness: 600, damping: 16 };

const AUTH_CSS = `
/* Auth speaks the landing page's language — black, hairlines, pixel mono,
   square corners — instead of the dashboard's glass panels. Two columns: a
   quiet brand rail, and the form on bare black. No card, no shadow, no glow. */
/* The landing page is square-cornered; squircle.css forces 10px on every
   input and button, so the auth surface opts out the same way / does. */
.ax-root *{border-radius:0!important}
.ax-root .ax-spin{border-radius:50%!important}

.ax-root{min-height:100vh;background:#000;color:#fff;
  font:400 15px/1.6 'Geist Sans',-apple-system,sans-serif;-webkit-font-smoothing:antialiased}
.ax-shell{display:grid;grid-template-columns:minmax(0,.92fr) minmax(0,1.08fr);min-height:100vh}

.ax-aside{position:sticky;top:0;display:grid;grid-template-rows:auto 1fr auto;gap:20px;overflow:hidden;
  max-height:100vh;padding:34px clamp(24px,4vw,54px) 30px;
  border-inline-end:1px solid rgba(255,255,255,.09)}
.ax-brand{display:inline-flex;align-items:center;gap:11px;color:#fff;text-decoration:none;
  font-weight:600;font-size:16px;letter-spacing:-.01em}
.ax-pitch{align-self:center;position:relative;z-index:1}
.ax-tag{margin:0;font-family:'Geist Pixel','Geist Mono',monospace;color:#FF571A;font-size:14.5px}
.ax-claim{margin:14px 0 0;font-family:'Geist Pixel','Geist Mono',monospace;font-weight:400;
  font-size:clamp(30px,3.3vw,44px);line-height:1.2}
.ax-line{margin:16px 0 0;max-width:30ch;color:#A6A6A6;font-size:14.5px;line-height:1.65}
.ax-foot{display:flex;gap:20px;font-family:'Geist Mono',monospace;font-size:11px;
  letter-spacing:.08em;text-transform:uppercase;color:#6E6E6E}
.ax-foot a{color:#6E6E6E;text-decoration:none;transition:color .18s}
.ax-foot a:hover{color:#fff}

.ax-main{display:grid;place-items:center;padding:clamp(34px,5vw,72px) clamp(20px,5vw,72px)}
.ax-card{width:100%;max-width:392px;min-width:0;text-align:left}
.ax-card-head{margin-bottom:26px}
.ax-h1{margin:0;font-family:'Geist Pixel','Geist Mono',monospace;font-weight:400;
  font-size:clamp(25px,2.5vw,32px);line-height:1.16;letter-spacing:-.01em}
.ax-sub{margin:10px 0 0;max-width:38ch;color:#A6A6A6;font-size:14px;line-height:1.6}
.ax-eyebrow{display:none}

/* tabs — a hairline segment, not a pill */
.ax-tabs{display:grid;grid-template-columns:1fr 1fr;margin:0 0 26px;
  border:1px solid rgba(255,255,255,.13)}
.ax-tab{position:relative;min-height:42px;border:0;background:transparent;color:#A6A6A6;
  font:inherit;font-size:13.5px;cursor:pointer;transition:color .2s}
.ax-tab+.ax-tab{border-inline-start:1px solid rgba(255,255,255,.13)}
.ax-tab:hover{color:#fff}
.ax-tab[aria-selected="true"]{color:#0A0A0A!important}
.ax-tab-thumb{position:absolute;inset:0;background:#fff;z-index:0}
.ax-tab > span:not(.ax-tab-thumb){position:relative;z-index:2}

/* fields — one hairline, one focus ring, nothing nested */
.ax-form{display:flex;flex-direction:column;gap:18px}
.ax-field{display:flex;flex-direction:column;gap:8px}
.ax-label{font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.16em;
  text-transform:uppercase;color:#8A8A86}
.ax-input{position:relative;display:flex;align-items:center;gap:10px;height:50px;padding:0 14px;
  border:1px solid rgba(255,255,255,.14);background:rgba(255,255,255,.02);
  transition:border-color .18s,background .18s}
.ax-input:hover{border-color:rgba(255,255,255,.26)}
.ax-input:focus-within{border-color:rgba(255,255,255,.55);background:rgba(255,255,255,.045)}
.ax-input > svg,.ax-input .ax-ico{flex:none;width:15px;height:15px;color:#6E6E6E}
.ax-input input{flex:1;min-width:0;height:100%;border:0;background:transparent;color:#fff;
  font:inherit;font-size:14px;letter-spacing:-.005em;
  outline:none!important;box-shadow:none!important;border-radius:0!important}
.ax-input input:focus,.ax-input input:focus-visible{outline:none!important;box-shadow:none!important}
.ax-input input::placeholder{color:#5C5C58}
.ax-input input:-webkit-autofill{-webkit-text-fill-color:#fff;caret-color:#fff;
  -webkit-box-shadow:0 0 0 1000px #0A0A0A inset}
.ax-input.ax-mono input{font-family:'Geist Mono',ui-monospace,monospace;font-size:12.5px;letter-spacing:.01em}
.ax-hint{margin:2px 0 0;font-size:11.5px;line-height:1.5;color:#6E6E6E}
.ax-eye{display:grid;place-items:center;flex:none;width:26px;height:26px;border:0;
  background:transparent;color:#6E6E6E;cursor:pointer;transition:color .18s}
.ax-eye:hover{color:#fff}

/* primary + secondary */
.ax-btn{display:inline-flex;align-items:center;justify-content:center;gap:8px;width:100%;height:50px;
  margin-top:6px;border:1px solid transparent;background:#fff;color:#000;font:inherit;
  font-size:14px;font-weight:500;cursor:pointer;transition:background .18s,border-color .18s,color .18s}
.ax-btn:hover:not(:disabled){background:#E8E8E8}
.ax-btn:active:not(:disabled){transform:translateY(1px)}
.ax-btn:disabled{opacity:.45;cursor:default}
.ax-btn-ghost{background:transparent;color:#fff;border-color:rgba(255,255,255,.14)}
.ax-btn-ghost:hover:not(:disabled){background:rgba(255,255,255,.06);border-color:rgba(255,255,255,.32)}
.ax-spin{width:13px;height:13px;border-radius:50%;border:1.5px solid rgba(0,0,0,.22);
  border-top-color:#000;animation:ax-spin .7s linear infinite}
.ax-btn-ghost .ax-spin{border-color:rgba(255,255,255,.25);border-top-color:#fff}
@keyframes ax-spin{to{transform:rotate(360deg)}}

/* provider row */
.ax-divider{display:flex;align-items:center;gap:12px;margin:26px 0 14px;
  font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.16em;
  text-transform:uppercase;color:#6E6E6E}
.ax-divider::before,.ax-divider::after{content:"";flex:1;height:1px;background:rgba(255,255,255,.1)}
.ax-oauth{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px}
.ax-oauth-btn{display:inline-flex;align-items:center;justify-content:center;gap:7px;height:44px;
  border:1px solid rgba(255,255,255,.14);background:transparent;color:#C9C8C2;font:inherit;
  font-size:12.5px;cursor:pointer;transition:border-color .18s,color .18s,background .18s}
.ax-oauth-btn:hover{border-color:rgba(255,255,255,.4);background:rgba(255,255,255,.04);color:#fff}
.ax-oauth-btn svg{width:15px;height:15px;flex:none}

.ax-link{display:inline-flex;align-items:center;gap:6px;padding:0;border:0;background:none;
  color:#A6A6A6;font:inherit;font-size:12.5px;cursor:pointer;transition:color .18s}
.ax-link:hover{color:#fff}
.ax-row-end{display:flex;justify-content:flex-end;margin-top:-4px}
.ax-passkey{display:flex;align-items:center;justify-content:center;gap:8px;width:100%;height:44px;
  margin:0 0 16px;border:1px solid rgba(255,255,255,.14);background:transparent;color:#C9C8C2;
  font:inherit;font-size:12.5px;cursor:pointer;transition:border-color .18s,color .18s,background .18s}
.ax-passkey:hover:not(:disabled){border-color:rgba(255,255,255,.4);background:rgba(255,255,255,.04);color:#fff}
.ax-passkey:disabled{cursor:default;color:#6E6E6E}
.ax-breathe{animation:ax-breathe 1.7s ease-in-out infinite}
@keyframes ax-breathe{0%,100%{opacity:.35}50%{opacity:1}}

.ax-strength{display:flex;align-items:center;gap:8px;margin-top:4px}
.ax-strength-bars{display:flex;gap:3px;flex:1}
.ax-strength-bars i{flex:1;height:2px;background:rgba(255,255,255,.12)}
.ax-strength-bars i.on{background:rgba(255,255,255,.6)}
.ax-strength-label{font-family:'Geist Mono',monospace;font-size:10px;color:#6E6E6E;
  letter-spacing:.1em;text-transform:uppercase}

.ax-banner{display:flex;align-items:flex-start;gap:9px;padding:13px 14px;
  border:1px solid rgba(255,87,26,.35);background:rgba(255,87,26,.07);color:#E8E7E1;
  font-size:12.5px;line-height:1.55;text-align:left}
.ax-banner svg{flex:none;margin-top:1px;color:#FF571A}

.ax-legal{margin:22px 0 0;font-size:11.5px;color:#6E6E6E;line-height:1.6}
.ax-legal a{color:#A6A6A6;text-decoration:none;transition:color .18s}
.ax-legal a:hover{color:#fff}

@media(max-width:900px){
  .ax-shell{grid-template-columns:1fr}
  .ax-aside{border-inline-end:0;border-bottom:1px solid rgba(255,255,255,.09);
    padding:22px 20px 24px;gap:16px}
  .ax-pitch{margin-top:2px}
  .ax-claim{font-size:26px}
  .ax-claim br{display:none}
  .ax-tree{display:none}
  .ax-tag,.ax-line{display:none}
  .ax-foot{margin-top:6px}
  .ax-main{padding:28px 20px 54px}
}
`;

interface AxFieldProps {
  id: string;
  label: string;
  icon?: React.ReactNode;
  type?: string;
  placeholder?: string;
  value: string;
  onChange: (value: string) => void;
  autoComplete?: string;
  autoFocus?: boolean;
  mono?: boolean;
  hint?: string;
  end?: React.ReactNode;
}

const AxField = ({ id, label, icon, end, hint, mono, onChange, ...rest }: AxFieldProps) => (
  <div className="ax-field">
    <label className="ax-label" htmlFor={id}>{label}</label>
    <div className={mono ? 'ax-input ax-mono' : 'ax-input'}>
      {icon}
      <input id={id} onChange={(e) => onChange(e.target.value)} {...rest} />
      {end}
    </div>
    {hint ? <p className="ax-hint">{hint}</p> : null}
  </div>
);

const AxButton = ({
  children, loading, ghost, ...rest
}: React.ButtonHTMLAttributes<HTMLButtonElement> & { loading?: boolean; ghost?: boolean }) => (
  <button className={ghost ? 'ax-btn ax-btn-ghost' : 'ax-btn'} {...rest} disabled={rest.disabled || loading}>
    {loading ? <span className="ax-spin" aria-hidden="true" /> : null}
    {children}
  </button>
);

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

      <div className="ax-root">
        <div className="ax-shell">
          <aside className="ax-aside">
            <Link to="/" className="ax-brand" aria-label="SquidCloud home">
              <PixelMark size={26} />
              <b>SquidCloud</b>
            </Link>

            <div className="ax-pitch">
              <p className="ax-tag">// zero-knowledge vault //</p>
              <h2 className="ax-claim">Your files,<br />only yours.</h2>
              <p className="ax-line">Sealed on your device before anything moves. We never hold the key.</p>
            </div>


            <footer className="ax-foot">
              <Link to="/pricing">Pricing</Link>
              <Link to="/help/docs">Docs</Link>
              <Link to="/support">Support</Link>
            </footer>
          </aside>

          <main className="ax-main">
            <section className="ax-card">
            <AnimatePresence mode="wait" initial={false}>
              {view === 'reset' && (
                <motion.div key="reset" {...viewAnim} transition={{ duration: reduce ? 0.01 : 0.18 }}>
                  <div className="ax-card-head">
                    <p className="ax-eyebrow">Account recovery</p>
                    <h1 className="ax-h1">Set a new password</h1>
                    <p className="ax-sub">
                      Your vault key is re-wrapped with this password, so your files stay readable.
                    </p>
                  </div>
                  <form onSubmit={handlePasswordReset} className="ax-form">
                    <AxField
                      id="new-password"
                      label="New password"
                      icon={<Lock className="h-4 w-4" />}
                      type={showPassword ? 'text' : 'password'}
                      placeholder="At least 8 characters"
                      value={newPassword}
                      onChange={setNewPassword}
                      autoComplete="new-password"
                      autoFocus
                      end={eyeToggle}
                    />
                    <AxField
                      id="confirm-password"
                      label="Confirm password"
                      icon={<Lock className="h-4 w-4" />}
                      type={showPassword ? 'text' : 'password'}
                      placeholder="Repeat your password"
                      value={confirmPassword}
                      onChange={setConfirmPassword}
                      autoComplete="new-password"
                    />
                    <AxField
                      id="recovery-phrase"
                      label="Vault recovery phrase"
                      icon={<KeyRound className="h-4 w-4" />}
                      type="password"
                      placeholder="24 words"
                      mono
                      hint="Required to keep access to files encrypted under the old key."
                      value={recoveryPhrase}
                      onChange={setRecoveryPhrase}
                      autoComplete="off"
                    />
                    <AxButton type="submit" loading={isLoading}>Update password</AxButton>
                  </form>
                </motion.div>
              )}

              {view === 'forgot' && (
                <motion.div key="forgot" {...viewAnim} transition={{ duration: reduce ? 0.01 : 0.18 }}>
                  <div className="ax-card-head">
                    <button type="button" className="ax-link" onClick={handleBackToLogin} style={{ marginBottom: 14 }}>
                      <Ico.ArrowLeft size={13} /> Back to sign in
                    </button>
                    <h1 className="ax-h1">Reset password</h1>
                    <p className="ax-sub">We&rsquo;ll email you a link to set a new password.</p>
                  </div>
                  {!resetEmailSent ? (
                    <form onSubmit={handleForgotPassword} className="ax-form">
                      <AxField
                        id="reset-email"
                        label="Email"
                        icon={<Mail className="h-4 w-4" />}
                        type="email"
                        placeholder="you@example.com"
                        value={email}
                        onChange={setEmail}
                        autoComplete="email"
                        autoFocus
                      />
                      <AxButton type="submit" loading={isLoading}>Send reset link</AxButton>
                    </form>
                  ) : (
                    <div className="ax-form">
                      <div className="ax-banner">
                        <ShieldCheck className="h-4 w-4" />
                        <span>
                          Reset link sent{email ? <> to <b>{email}</b></> : null}. It expires in one hour.
                        </span>
                      </div>
                      <AxButton ghost onClick={handleBackToLogin}>Return to sign in</AxButton>
                    </div>
                  )}
                </motion.div>
              )}

              {(view === 'login' || view === 'signup') && (
                <motion.div key="auth" {...viewAnim} transition={{ duration: reduce ? 0.01 : 0.18 }}>
                  <div className="ax-card-head">
                    <h1 className="ax-h1">{isLogin ? 'Welcome back' : 'Create your vault'}</h1>
                    <p className="ax-sub">
                      {isLogin
                        ? 'Sign in to reach files only you can read.'
                        : 'Unlimited storage, encrypted on your device before it moves.'}
                    </p>
                  </div>

                  <div className="ax-tabs" role="tablist" aria-label="Authentication mode">
                    {[{ value: 'login', label: 'Sign in' }, { value: 'signup', label: 'Create account' }].map((tab) => {
                      const on = (tab.value === 'login') === isLogin;
                      return (
                        <button
                          key={tab.value}
                          type="button"
                          role="tab"
                          aria-selected={on}
                          className="ax-tab"
                          onClick={() => {
                            const next = tab.value === 'login';
                            if (next === isLogin) return;
                            setIsLogin(next);
                            setPassword('');
                            setShowPassword(false);
                          }}
                        >
                          {on && <motion.span layoutId="ax-tab-thumb" className="ax-tab-thumb" transition={THUMB} />}
                          <span style={{ position: 'relative', zIndex: 1 }}>{tab.label}</span>
                        </button>
                      );
                    })}
                  </div>

                  {isLogin && passkeyAvailable && (
                    <button type="button" className="ax-passkey" onClick={handlePasskeyLogin} disabled={passkeyLoading}>
                      <Fingerprint className={passkeyLoading ? 'ax-breathe' : ''} style={{ width: 15, height: 15 }} />
                      {passkeyLoading ? 'Waiting for your device…' : 'Use a passkey instead'}
                    </button>
                  )}

                  <form onSubmit={handleSubmit} className="ax-form">
                    <AnimatePresence initial={false}>
                      {!isLogin && (
                        <motion.div
                          key="name-field"
                          initial={reduce ? { opacity: 0 } : { opacity: 0, height: 0 }}
                          animate={{ opacity: 1, height: 'auto' }}
                          exit={reduce ? { opacity: 0 } : { opacity: 0, height: 0 }}
                          transition={{ duration: reduce ? 0.01 : 0.22, ease: [0.2, 0.8, 0.2, 1] }}
                          style={{ overflow: 'hidden' }}
                        >
                          <AxField
                            id="name"
                            label="Full name"
                            icon={<User className="h-4 w-4" />}
                            placeholder="Ada Lovelace"
                            value={name}
                            onChange={setName}
                            autoComplete="name"
                            autoFocus={!isLogin}
                          />
                        </motion.div>
                      )}
                    </AnimatePresence>

                    <AxField
                      id="email"
                      label="Email"
                      icon={<Mail className="h-4 w-4" />}
                      type="email"
                      placeholder="you@example.com"
                      value={email}
                      onChange={setEmail}
                      autoComplete={isLogin ? 'username' : 'email'}
                      autoFocus={isLogin}
                    />

                    <div className={shakeClass}>
                      <AxField
                        id="password"
                        label="Password"
                        icon={<Lock className="h-4 w-4" />}
                        type={showPassword ? 'text' : 'password'}
                        placeholder={isLogin ? 'Your password' : 'At least 8 characters'}
                        value={password}
                        onChange={setPassword}
                        autoComplete={isLogin ? 'current-password' : 'new-password'}
                        end={eyeToggle}
                      />
                      {isLogin ? (
                        <div className="ax-row-end">
                          <button type="button" className="ax-link" onClick={() => setShowForgotPassword(true)}>
                            Forgot password?
                          </button>
                        </div>
                      ) : password ? (
                        <div className="ax-strength" aria-live="polite">
                          <div className="ax-strength-bars">
                            {[1, 2, 3, 4, 5].map((i) => <i key={i} className={i <= (strength || 0) ? 'on' : ''} />)}
                          </div>
                          <span className="ax-strength-label">{strengthLabel}</span>
                        </div>
                      ) : null}
                    </div>

                    <AxButton type="submit" loading={isLoading}>
                      {isLogin ? 'Sign in' : 'Create account'}
                    </AxButton>
                  </form>

                  <div className="ax-divider">or continue with</div>
                  <div className="ax-oauth" aria-label="Continue with a provider">
                    <button type="button" className="ax-oauth-btn" onClick={() => handleOAuthSignIn('github')} aria-label="Continue with GitHub">
                      <Github className="h-4 w-4" />
                      <span>GitHub</span>
                    </button>
                    <button type="button" className="ax-oauth-btn" onClick={() => handleOAuthSignIn('google')} aria-label="Continue with Google">
                      <GoogleMark />
                      <span>Google</span>
                    </button>
                    <button type="button" className="ax-oauth-btn" onClick={() => handleOAuthSignIn('discord')} aria-label="Continue with Discord">
                      <DiscordMark />
                      <span>Discord</span>
                    </button>
                  </div>

                  <p className="ax-legal">
                    By continuing you agree to our <Link to="/terms">Terms</Link> and{' '}
                    <Link to="/privacy">Privacy Policy</Link>.
                  </p>
                </motion.div>
              )}
            </AnimatePresence>
            </section>
          </main>
        </div>
      </div>
    </AppShell>
  );
};

export default Auth;
