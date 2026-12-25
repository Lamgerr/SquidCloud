/* Dev-only stand-in for AuthContext so the dashboard mounts signed in.
   Not part of the build. */
import React from 'react';

const user: any = {
  id: 'u-1',
  aud: 'authenticated',
  role: 'authenticated',
  email: 'lamger@squidcloud.io',
  email_confirmed_at: new Date().toISOString(),
  created_at: new Date(Date.now() - 400 * 864e5).toISOString(),
  user_metadata: { full_name: 'lamger' },
  app_metadata: { provider: 'email' },
};

const session: any = {
  access_token: 'dev-token',
  refresh_token: 'dev-refresh',
  token_type: 'bearer',
  expires_in: 3600,
  expires_at: Math.floor(Date.now() / 1000) + 3600,
  user,
};

const profile: any = {
  id: 'u-1',
  email: 'lamger@squidcloud.io',
  full_name: 'lamger',
  is_premium: true,
  tier: 'supporter-plus',
  avatar_url: null,
  storage_used: 734003200,
  onboarding_complete: true,
  master_key_set: true,
  encryption_enabled: true,
  created_at: new Date(Date.now() - 400 * 864e5).toISOString(),
};

const noop = async () => {};

const value = {
  session,
  user,
  profile,
  loading: false,
  isNewUser: false,
  aalLevel: 'aal1',
  mfaRequired: false,
  signIn: noop,
  signUp: noop,
  signOut: noop,
  githubSignIn: noop,
  refreshSession: noop,
  refreshProfile: noop,
  refreshAalLevel: noop,
  completeMfaChallenge: () => {},
};

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => <>{children}</>;
export const useAuth = () => value as any;
