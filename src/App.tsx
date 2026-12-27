
import { Toaster } from "@/components/ui/toaster";
import { TooltipProvider } from "@/components/ui/tooltip";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { BrowserRouter, Routes, Route, useLocation, useNavigate } from "react-router-dom";
import { AuthProvider } from "@/contexts/AuthContext";
import { useAuth } from "@/contexts/AuthContext";
import { ThemeProvider } from "@/contexts/ThemeContext";
import { SquidsetThemeProvider } from "@/contexts/SquidsetThemeContext";
import { BiometricAuthProvider } from "@/contexts/BiometricAuthContext";
import { BYOKProvider } from "@/contexts/BYOKContext";
import ProtectedRoute from "@/components/ProtectedRoute";
import MainHeader from "@/components/MainHeader";
import VersionChecker from "@/components/VersionChecker";
import UpdateAnnouncement from "@/components/UpdateAnnouncement";
import MobileUploadNotification from "@/components/MobileUploadNotification";
// SquidGuard overlay disabled (devtools detection is bypassable and disruptive to developers)
import MobileDownloadNotification from "@/components/MobileDownloadNotification";
import MaintenanceBanner from "@/components/MaintenanceBanner";
import ServiceWorkerManager from "@/utils/serviceWorkerManager";
import { SignalsBridge } from "@/components/SignalsBridge";
import { useEffect, lazy, Suspense, type ReactNode } from "react";
import Index from "./pages/Index";
import { AnimatePresence, motion } from "framer-motion";
import { useAnimationConfig } from "@/hooks/use-animation-config";
import { KeyboardShortcutsProvider, KeyboardShortcutsOverlay } from "@/components/KeyboardShortcuts";
import BlackoutOverlay from "@/components/BlackoutOverlay";

const queryClient = new QueryClient();

const Auth = lazy(() => import("./pages/Auth"));
const PasskeyPage = lazy(() => import("./pages/PasskeyPage"));
const OAuthCallback = lazy(() => import("./pages/OAuthCallback"));
const ImportOAuthCallback = lazy(() => import("./pages/ImportOAuthCallback"));
const Dashboard = lazy(() => import("./pages/Dashboard"));
const Profile = lazy(() => import("./pages/Profile"));
const Settings = lazy(() => import("./pages/Settings"));
const AccountSettings = lazy(() => import("./pages/AccountSettings"));
const DeveloperAPI = lazy(() => import("./pages/DeveloperAPI"));
const WebhooksPage = lazy(() => import("./pages/WebhooksPage"));
import { ErrorBoundary } from "./components/ErrorBoundary";
const CbCode = lazy(() => import("./pages/cbCode"));
const PDFViewerPage = lazy(() => import("./pages/PDFViewerPage"));
const APIStatus = lazy(() => import("./pages/APIStatus"));
const RepoCreation = lazy(() => import("./pages/RepoCreation"));
const RepoCreationPassword = lazy(() => import("./pages/RepoCreationPassword"));
const OnboardingSetup = lazy(() => import("./pages/OnboardingSetup"));
const NotFound = lazy(() => import("./pages/NotFound"));

const SharePage = lazy(() => import("./pages/SharePage"));
const TermsOfService = lazy(() => import("./pages/TermsOfService"));
const PrivacyPolicy = lazy(() => import("./pages/PrivacyPolicy"));
const AnalyticsDashboard = lazy(() => import("./components/AnalyticsDashboard"));
const SecurityCenter = lazy(() => import("./components/SecurityCenter"));
const SignalsPage = lazy(() => import("./pages/SignalsPage"));
const StoragePage = lazy(() => import("./pages/StoragePage"));
const ExtensionLab = lazy(() => import("./pages/ExtensionLab"));
const Documentation = lazy(() => import("./pages/Documentation"));
const PatchNotes = lazy(() => import("./pages/PatchNotes"));
const WorkspaceInvite = lazy(() => import("./pages/WorkspaceInvite"));
const FileRequestPage = lazy(() => import("./pages/FileRequestPage"));
const Scripts = lazy(() => import("./pages/Scripts"));
const RunHistory = lazy(() => import("./pages/RunHistory"));
const ScriptEditor = lazy(() => import("./pages/ScriptEditor"));
const ManageSharesPage = lazy(() => import("./pages/ManageSharesPage"));
const CLIDocs = lazy(() => import("./pages/CLIDocs"));
const CliDevice = lazy(() => import("./pages/CliDevice"));
const CliAuthorize = lazy(() => import("./pages/CliAuthorize"));
const BetaSubstrate = lazy(() => import("./pages/BetaSubstrate"));
const SupportPage = lazy(() => import("./pages/SupportPage"));
const SquidVeilDocs = lazy(() => import("./pages/SquidVeilDocs"));
const PricingPage = lazy(() => import("./pages/PricingPage"));
const BrandDevPage = lazy(() => import("./pages/BrandDevPage"));
const SquidFSPage = lazy(() => import("./pages/SquidFSPage"));
const CheckoutPage = lazy(() => import("./pages/CheckoutPage"));
const EmbedPage = lazy(() => import("./pages/EmbedPage"));
const HybridNoteEditor = lazy(() => import("./components/drawing/HybridNoteEditor"));
const GitHubOAuthCallback = lazy(() => import("./pages/GitHubOAuthCallback"));
const OAuthConsent = lazy(() => import("./pages/OAuthConsent"));

const RouteSuspense = ({ children }: { children: ReactNode }) => (
  <Suspense fallback={<div className="flex min-h-[30vh] items-center justify-center text-sm text-muted-foreground">Loading...</div>}>
    {children}
  </Suspense>
);

// Animated wrapper for route transitions
const AnimatedRoute = ({ children }: { children: ReactNode }) => {
  const { page, pageTransition } = useAnimationConfig();

  return (
    <motion.div
      initial="initial"
      animate="animate"
      exit="exit"
      variants={page}
      transition={pageTransition}
    >
      {children}
    </motion.div>
  );
};

// Transfer notifications only. Deep links and share-intents are handled by
// the native shells in `native/`; on the web, OAuth returns through the
// /oauth/callback route and Supabase's own session detection.
const TransferNotifications = () => (
  <>
    <MobileUploadNotification />
    <MobileDownloadNotification />
  </>
);

const AppContent = () => {
  const location = useLocation();

  // Global clean layer applies to every route except the marketing pages.
  useEffect(() => {
    const path = location.pathname;
    const excluded = path === '/' || path === '/pricing' || path === '/checkout';
    document.documentElement.dataset.sqClean = excluded ? 'off' : 'on';
    document.documentElement.dataset.sqPage = path.split('/')[1] || 'dashboard';
  }, [location.pathname]);
  // First path segment allow-list: anything else falls through to the
  // catch-all 404 route, which renders chromeless (no global header).
  const KNOWN_FIRST_SEGMENTS = new Set([
    '', 'auth', 'passkey', 'oauth', 'github', 'dashboard', 'notes', 'manage', 'profile',
    'settings', 'analytics', 'security', 'signals', 'storage', 'scripts',
    'developer-api', 'webhooks', 'extensions', 'cc', 'cbcode', 'cb', 's',
    'share', 'file', 'r', 'workspace', 'onboarding', 'repo', 'terms',
    'privacy', 'legal', 'support', 'pricing', 'beta', 'checkout', 'cli',
    'help', 'squidfs', 'embed', 'ad',
  ]);
  const firstSeg = location.pathname.split('/')[1] ?? '';
  const isNotFound = !KNOWN_FIRST_SEGMENTS.has(firstSeg);
  // Pages with their own in-page TopBar (squid-app workbench layer) render
  // their own nav — the global MainHeader is deprecated there to avoid
  // double stacked navbars.
  const noHeaderExact = ['/', '/auth', '/passkey', '/dashboard', '/onboarding', '/pricing', '/developer-api', '/settings/account', '/checkout'];
  const noHeaderPrefix = ['/cb/pdf/viewer', '/scripts', '/help/docs'];
  const showHeader = !isNotFound && !(
    noHeaderExact.some(path => path === location.pathname) ||
    noHeaderPrefix.some(prefix => location.pathname === prefix || location.pathname.startsWith(prefix + '/'))
  );
  const showMaintenanceBanner = !location.pathname.startsWith('/ad/');

  return (
    <div className="min-h-screen bg-background font-sans antialiased">
      {/* <SquidGuardOverlay /> */}
      <AuthProvider>
        <BiometricAuthProvider>
          <BYOKProvider>
            <VersionChecker />
            <UpdateAnnouncement />
            {showMaintenanceBanner && <MaintenanceBanner />}
            {showHeader && <MainHeader />}
            <Toaster />
            <SignalsBridge />
            <TransferNotifications />
            <AnimatePresence mode="wait" initial={false}>
          <Routes location={location} key={location.pathname}>
          <Route path="/" element={<AnimatedRoute><Index /></AnimatedRoute>} />
          <Route path="/auth" element={<AnimatedRoute><RouteSuspense><Auth /></RouteSuspense></AnimatedRoute>} />
          <Route path="/passkey" element={<RouteSuspense><PasskeyPage /></RouteSuspense>} />
          <Route path="/auth/callback" element={<AnimatedRoute><RouteSuspense><OAuthCallback /></RouteSuspense></AnimatedRoute>} />
          <Route path="/oauth/callback" element={<AnimatedRoute><RouteSuspense><OAuthCallback /></RouteSuspense></AnimatedRoute>} />
          <Route path="/oauth/consent" element={<AnimatedRoute><RouteSuspense><OAuthConsent /></RouteSuspense></AnimatedRoute>} />
          <Route path="/github/oauth/callback" element={<AnimatedRoute><RouteSuspense><GitHubOAuthCallback /></RouteSuspense></AnimatedRoute>} />
          <Route path="/oauth/migration-callback" element={<AnimatedRoute><RouteSuspense><ImportOAuthCallback /></RouteSuspense></AnimatedRoute>} />
          <Route path="/dashboard" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <ErrorBoundary>
                  <Dashboard />
                </ErrorBoundary>
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/notes" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <ErrorBoundary>
                  <HybridNoteEditor />
                </ErrorBoundary>
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/manage/shares" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <ManageSharesPage />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/profile" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <Profile />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/settings" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <Settings />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/settings/account" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <AccountSettings />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/analytics" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <AnalyticsDashboard />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/security" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <SecurityCenter />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/signals" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <SignalsPage />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/storage" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <StoragePage />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/scripts" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <Scripts />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/scripts/new" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <ScriptEditor />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/scripts/:id/runs" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <RunHistory />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/scripts/:id/edit" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <ScriptEditor />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/developer-api" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <DeveloperAPI />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/webhooks" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <WebhooksPage />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/extensions" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <ExtensionLab />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/cc/api/status" element={<AnimatedRoute><RouteSuspense><APIStatus /></RouteSuspense></AnimatedRoute>} />
          <Route path="/cbcode/:folderId?" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <ErrorBoundary>
                  <CbCode />
                </ErrorBoundary>
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />

          {/* PDF Viewer Route */}
          <Route path="/cb/pdf/viewer/:id" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <PDFViewerPage />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />

          {/* Public Share Routes - No authentication required */}
          <Route path="/s/:shareId" element={<AnimatedRoute><RouteSuspense><SharePage /></RouteSuspense></AnimatedRoute>} />
          <Route path="/share/:shareId" element={<AnimatedRoute><RouteSuspense><SharePage /></RouteSuspense></AnimatedRoute>} /> {/* Legacy redirect */}
          <Route path="/file/:id" element={<AnimatedRoute><RouteSuspense><SharePage /></RouteSuspense></AnimatedRoute>} /> {/* Legacy redirect */}
          <Route path="/r/:slug" element={<AnimatedRoute><RouteSuspense><FileRequestPage /></RouteSuspense></AnimatedRoute>} />
          <Route path="/workspace/invite/:token" element={<AnimatedRoute><RouteSuspense><WorkspaceInvite /></RouteSuspense></AnimatedRoute>} />
          <Route path="/workspace/invite" element={<AnimatedRoute><RouteSuspense><WorkspaceInvite /></RouteSuspense></AnimatedRoute>} />

          {/* Onboarding and Repo Creation Routes */}
          <Route path="/onboarding" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <OnboardingSetup />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/r/c/:count" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <RepoCreation />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />
          <Route path="/repo/create" element={
            <AnimatedRoute>
            <RouteSuspense>
              <ProtectedRoute>
                <RepoCreationPassword />
              </ProtectedRoute>
            </RouteSuspense>
            </AnimatedRoute>
          } />

          {/* Legal Routes */}
          <Route path="/terms" element={<AnimatedRoute><RouteSuspense><TermsOfService /></RouteSuspense></AnimatedRoute>} />
          <Route path="/privacy" element={<AnimatedRoute><RouteSuspense><PrivacyPolicy /></RouteSuspense></AnimatedRoute>} />
          <Route path="/legal/tos" element={<AnimatedRoute><RouteSuspense><TermsOfService /></RouteSuspense></AnimatedRoute>} />
          <Route path="/legal/privacy" element={<AnimatedRoute><RouteSuspense><PrivacyPolicy /></RouteSuspense></AnimatedRoute>} />

          {/* Support */}
          <Route path="/support" element={<AnimatedRoute><RouteSuspense><SupportPage /></RouteSuspense></AnimatedRoute>} />

          {/* Pricing & Checkout */}
          <Route path="/pricing" element={<AnimatedRoute><RouteSuspense><PricingPage /></RouteSuspense></AnimatedRoute>} />
          <Route path="/dev/brand" element={<Suspense fallback={null}><BrandDevPage /></Suspense>} />
          <Route path="/dev/brand/:kind" element={<Suspense fallback={null}><BrandDevPage /></Suspense>} />
          <Route path="/beta" element={<AnimatedRoute><RouteSuspense><BetaSubstrate /></RouteSuspense></AnimatedRoute>} />
          <Route path="/beta/substrate" element={<AnimatedRoute><RouteSuspense><BetaSubstrate /></RouteSuspense></AnimatedRoute>} />
          <Route path="/checkout" element={<AnimatedRoute><RouteSuspense><CheckoutPage /></RouteSuspense></AnimatedRoute>} />

          {/* CLI Docs */}
          <Route path="/cli" element={<AnimatedRoute><RouteSuspense><CLIDocs /></RouteSuspense></AnimatedRoute>} />
          <Route path="/cli/device" element={<AnimatedRoute><RouteSuspense><CliDevice /></RouteSuspense></AnimatedRoute>} />
          <Route path="/cli/authorize" element={<AnimatedRoute><RouteSuspense><CliAuthorize /></RouteSuspense></AnimatedRoute>} />

          {/* Documentation & Help Routes */}
          <Route path="/help/docs" element={<AnimatedRoute><RouteSuspense><Documentation /></RouteSuspense></AnimatedRoute>} />
          <Route path="/help/docs/:slug" element={<AnimatedRoute><RouteSuspense><Documentation /></RouteSuspense></AnimatedRoute>} />

          {/* Patch Notes Routes */}
          <Route path="/help/docs/notes" element={<AnimatedRoute><RouteSuspense><PatchNotes /></RouteSuspense></AnimatedRoute>} />
          <Route path="/help/docs/notes/:id" element={<AnimatedRoute><RouteSuspense><PatchNotes /></RouteSuspense></AnimatedRoute>} />

          {/* SquidVeil Docs */}
          <Route path="/help/squidveil" element={<AnimatedRoute><RouteSuspense><SquidVeilDocs /></RouteSuspense></AnimatedRoute>} />

          {/* SquidFS Docs */}
          <Route path="/squidfs" element={<AnimatedRoute><RouteSuspense><SquidFSPage /></RouteSuspense></AnimatedRoute>} />

          {/* SquidEmbed public embed viewer */}
          <Route path="/embed/:token" element={<AnimatedRoute><RouteSuspense><EmbedPage /></RouteSuspense></AnimatedRoute>} />

          {/* Catch all route */}
          <Route path="*" element={<AnimatedRoute><RouteSuspense><NotFound /></RouteSuspense></AnimatedRoute>} />
        </Routes>
            </AnimatePresence>
            <KeyboardShortcutsOverlay />
          </BYOKProvider>
        </BiometricAuthProvider>
      </AuthProvider>
    </div>
  );
};

function App() {
  return (
    <BrowserRouter 
      future={{
        v7_startTransition: true,
        v7_relativeSplatPath: true
      }}
    >
      <QueryClientProvider client={queryClient}>
        <BlackoutOverlay />
        <ThemeProvider>
          <SquidsetThemeProvider>
            <TooltipProvider>
              <KeyboardShortcutsProvider>
                <AppContent />
              </KeyboardShortcutsProvider>
            </TooltipProvider>
          </SquidsetThemeProvider>
        </ThemeProvider>
      </QueryClientProvider>
    </BrowserRouter>
  );
}

export default App;
