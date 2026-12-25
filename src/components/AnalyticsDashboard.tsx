import React, { useState, useEffect } from 'react';
import { Button } from '@/components/ui/button';
import { TabHeader } from '@/components/dashboard/TabHeader';
import { Badge } from '@/components/ui/badge';
import {
  BarChart3,
  TrendingUp,
  TrendingDown,
  HardDrive,
  Activity,
  Download,
  Upload,
  Eye,
  Share2,
  CheckCircle,
  RefreshCw,
  PieChart,
  LineChart,
  ArrowLeft,
  Gauge,
  Wifi,
  ShieldCheck
} from '@/lib/icon-map';
import {
  AreaChart,
  Area,
  BarChart,
  Bar,
  PieChart as RechartsPieChart,
  Pie,
  Cell,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  ResponsiveContainer,
  LineChart as RechartsLineChart,
  Line
} from 'recharts';
import { analyticsService, StorageMetrics, ActivityMetrics, PerformanceMetrics } from '@/services/analytics-service';
import { useToast } from '@/hooks/use-toast';
import { Loader } from '@/components/ui/Loader';
import { useIsMobile } from '@/hooks/use-mobile';
import { useNavigate } from 'react-router-dom';
import { cn } from '@/lib/utils';

/* Single-hue sequential palette: primary steps down, then muted.
   Slices encode magnitude, not categories — no rainbow. */
const COLORS = [
  'hsl(var(--primary))',
  'hsl(var(--primary) / 0.68)',
  'hsl(var(--primary) / 0.48)',
  'hsl(var(--primary) / 0.32)',
  'hsl(var(--muted-foreground) / 0.45)',
  'hsl(var(--muted-foreground) / 0.28)',
];

interface MetricCardProps {
  title: string;
  value: string | number;
  change?: number;
  icon: React.ReactNode;
  className?: string;
}

/* A delta only means something against a real baseline. Three-digit growth
   off a near-empty period reads as a broken number, so it is reported as
   `new`; a flat period says nothing at all and stays quiet. */
const deltaLabel = (change: number): string | null => {
  if (!Number.isFinite(change) || change === 0) return null;
  if (Math.abs(change) >= 1000) return 'new';
  return `${Math.round(Math.abs(change))}%`;
};

const MetricCard: React.FC<MetricCardProps> = ({ title, value, change, icon, className = '' }) => {
  const delta = change === undefined ? null : deltaLabel(change);
  return (
    <div className={`sq-card ${className}`}>
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="sq-stat-label">{title}</p>
          <h3 className="sq-stat-value">{value}</h3>
          {delta && (
            <span
              className="mt-2 inline-flex items-center gap-1 text-[11px]"
              title="Change over the last 30 days"
              style={{ color: change! >= 0 ? 'rgba(255,255,255,.62)' : 'rgba(229,121,111,.85)' }}
            >
              {delta === 'new'
                ? <span className="font-mono text-[10px] uppercase tracking-[.08em]">new</span>
                : (
                  <>
                    {change! >= 0 ? <TrendingUp className="w-3 h-3" /> : <TrendingDown className="w-3 h-3" />}
                    {delta}
                  </>
                )}
            </span>
          )}
        </div>
        <span className="text-white/35">{icon}</span>
      </div>
    </div>
  );
};

const AnalyticsDashboard = () => {
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [storageMetrics, setStorageMetrics] = useState<StorageMetrics | null>(null);
  const [activityMetrics, setActivityMetrics] = useState<ActivityMetrics | null>(null);
  const [performanceMetrics, setPerformanceMetrics] = useState<PerformanceMetrics | null>(null);
  const [activeTab, setActiveTab] = useState('overview');
  const { toast } = useToast();
  const isMobile = useIsMobile();
  const navigate = useNavigate();

  const loadAnalytics = async () => {
    try {
      setLoading(true);
      const [storage, activity, performance] = await Promise.all([
        analyticsService.getStorageMetrics(),
        analyticsService.getActivityMetrics(),
        analyticsService.getPerformanceMetrics()
      ]);

      setStorageMetrics(storage);
      setActivityMetrics(activity);
      setPerformanceMetrics(performance);
    } catch (error) {
      console.error('Failed to load analytics:', error);
      toast({
        title: "Failed to load analytics",
        description: "There was an error loading your analytics data",
        variant: "destructive"
      });
    } finally {
      setLoading(false);
    }
  };

  const refreshAnalytics = async () => {
    setRefreshing(true);
    await loadAnalytics();
    setRefreshing(false);
    toast({
      title: "Analytics refreshed",
      description: "Your analytics data has been updated"
    });
  };

  useEffect(() => {
    loadAnalytics();
  }, []);

  const formatBytes = (bytes: number) => {
    if (bytes === -1) return 'Unlimited';
    if (bytes === 0) return '0 Bytes';
    const k = 1024;
    const sizes = ['Bytes', 'KB', 'MB', 'GB', 'TB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(2)) + ' ' + sizes[i];
  };

  const formatPercentage = (value: number, total: number) => {
    if (total === -1) return 'N/A'; // Unlimited storage
    return total > 0 ? ((value / total) * 100).toFixed(1) + '%' : '0%';
  };

  if (loading) {
    return (
      <div className="flex items-center justify-center h-64">
        <Loader />
      </div>
    );
  }

  const storageUsageData = storageMetrics ?
    storageMetrics.totalStorage === -1 ?
      [{ name: 'Used', value: storageMetrics.usedStorage, color: 'hsl(var(--primary))' }] : // For unlimited, only show used
      [
        { name: 'Used', value: storageMetrics.usedStorage, color: 'hsl(var(--primary))' },
        { name: 'Available', value: storageMetrics.availableStorage, color: 'hsl(var(--muted))' }
      ] : [];

  const fileTypeData = storageMetrics ? 
    Object.entries(storageMetrics.fileTypes).map(([type, count]) => ({
      name: type,
      value: count
    })) : [];

  /* Per-type rows for the storage card: bytes drive the bar, counts ride
     along in the meta line so one glance answers both "what" and "how much". */
  const fileTypeBreakdown = storageMetrics
    ? Object.entries(storageMetrics.storageByType)
        .map(([name, bytes]) => ({
          name,
          bytes,
          count: storageMetrics.fileTypes[name] ?? 0,
          share: storageMetrics.usedStorage > 0 ? (bytes / storageMetrics.usedStorage) * 100 : 0,
        }))
        .sort((a, b) => b.bytes - a.bytes)
    : [];

  const storageByTypeData = storageMetrics ?
    Object.entries(storageMetrics.storageByType).map(([type, size]) => ({
      name: type,
      value: size,
      displayValue: formatBytes(size)
    })) : [];

  // Mobile UI
  if (isMobile) {
    return (
      <div className="min-h-screen pb-24">
        {/* Mobile Header */}
        <div className="sticky top-0 z-50 pt-[env(safe-area-inset-top)]">
          <div className="bg-card/80 border-b border-border/60">
            <div className="px-4 py-3 flex items-center gap-3">
              <Button
                variant="ghost"
                size="icon"
                className="h-10 w-10 rounded-xl bg-muted/40 hover:bg-muted/70 text-foreground/80 hover:text-foreground"
                onClick={() => navigate('/dashboard')}
              >
                <ArrowLeft className="h-5 w-5" />
              </Button>
              <div className="flex-1">
                <div className="flex items-center gap-2">
                  <h1 className="text-lg font-semibold text-foreground">Analytics</h1>
                </div>
                <p className="text-xs text-muted-foreground/70">Storage &amp; activity</p>
              </div>
              <Button
                variant="ghost"
                size="icon"
                className="h-10 w-10 rounded-xl bg-muted/40 hover:bg-muted/70 text-foreground/80 hover:text-foreground"
                onClick={refreshAnalytics}
                disabled={refreshing}
              >
                <RefreshCw className={`h-5 w-5 ${refreshing ? 'animate-spin' : ''}`} />
              </Button>
            </div>

            <div className="px-4 pb-3 overflow-x-auto scrollbar-hide">
              <div className="flex gap-2 min-w-max">
                {[
                  { value: 'overview', label: 'Overview', icon: BarChart3 },
                  { value: 'storage', label: 'Storage', icon: HardDrive },
                  { value: 'activity', label: 'Activity', icon: Activity },
                  { value: 'performance', label: 'Performance', icon: Gauge },
                ].map((tab) => {
                  const Icon = tab.icon;
                  const isMobileTabActive = activeTab === tab.value;
                  return (
                    <button
                      key={tab.value}
                      onClick={() => setActiveTab(tab.value)}
                      className={cn(
                        'flex items-center gap-2 px-4 py-2.5 rounded-xl text-sm font-medium transition-all duration-200 active:scale-95',
                        isMobileTabActive
                          ? 'bg-primary/15 text-primary border border-primary/25'
                          : 'bg-muted/40 text-muted-foreground hover:bg-muted/70 hover:text-foreground border border-transparent'
                      )}
                    >
                      <Icon className="h-4 w-4" />
                      <span>{tab.label}</span>
                    </button>
                  );
                })}
              </div>
            </div>
          </div>
        </div>

        <div className="p-4 space-y-4">
          {activeTab === 'overview' && (
            <div className="space-y-4 animate-in fade-in duration-300">
              <div className="grid grid-cols-2 gap-3">
                <div className="relative overflow-hidden rounded-lg bg-card/60 border border-border/60 p-4">
                  <div className="absolute -top-4 -right-4 w-20 h-20 bg-primary/10 rounded-full blur-2xl" />
                  <div className="relative z-10">
                    <BarChart3 className="h-5 w-5 text-primary mb-2" />
                    <div className="text-2xl font-bold text-foreground">{storageMetrics?.fileCount || 0}</div>
                    <div className="text-xs text-muted-foreground/70">Total Files</div>
                    {(activityMetrics?.filesGrowth || 0) !== 0 && (
                      <div className="flex items-center gap-1 mt-1">
                        {(activityMetrics?.filesGrowth || 0) >= 0 ? <TrendingUp className="h-3 w-3 text-white/50" /> : <TrendingDown className="h-3 w-3 text-[color:rgba(229,121,111,.9)]" />}
                        <span className={`text-xs ${(activityMetrics?.filesGrowth || 0) >= 0 ? 'text-white/50' : 'text-[color:rgba(229,121,111,.9)]'}`}>{(activityMetrics?.filesGrowth || 0) >= 0 ? '+' : ''}{activityMetrics?.filesGrowth}% this week</span>
                      </div>
                    )}
                  </div>
                </div>
                <div className="relative overflow-hidden rounded-lg bg-card/60 border border-border/60 p-4">
                  <div className="absolute -bottom-4 -left-4 w-20 h-20 bg-primary/10 rounded-full blur-2xl" />
                  <div className="relative z-10">
                    <HardDrive className="h-5 w-5 text-primary mb-2" />
                    <div className="text-xl font-bold text-foreground">{formatBytes(storageMetrics?.usedStorage || 0)}</div>
                    <div className="text-xs text-muted-foreground">Storage Used</div>
                    <div className="flex items-center gap-1 mt-1">
                      <TrendingUp className="h-3 w-3 text-white/50" />
                      <span className="text-xs text-white/50">+{storageMetrics?.storageGrowth || 0}%</span>
                    </div>
                  </div>
                </div>
                <div className="sq-card">
                  <div className="flex items-center gap-2 mb-3">
                    <Eye className="h-4 w-4 text-primary" />
                    <span className="text-[10px] uppercase tracking-wider text-muted-foreground/70">Views</span>
                  </div>
                  <div className="text-2xl font-bold text-foreground">{activityMetrics?.views || 0}</div>
                </div>
                <div className="sq-card">
                  <div className="flex items-center gap-2 mb-3">
                    <Download className="h-4 w-4 text-primary" />
                    <span className="text-[10px] uppercase tracking-wider text-muted-foreground/70">Downloads</span>
                  </div>
                  <div className="text-2xl font-bold text-foreground">{activityMetrics?.downloads || 0}</div>
                </div>
              </div>

              <div className="sq-card">
                <h3 className="sq-card-head mb-4">
                  <Activity className="h-4 w-4 text-white/40" />
                  Activity Over Time
                </h3>
                <ResponsiveContainer width="100%" height={200}>
                  <AreaChart data={activityMetrics?.dailyActivity || []}>
                    <defs>
                      <linearGradient id="colorUploadsMob" x1="0" y1="0" x2="0" y2="1">
                        <stop offset="5%" stopColor="hsl(var(--primary))" stopOpacity={0.3}/>
                        <stop offset="95%" stopColor="hsl(var(--primary))" stopOpacity={0}/>
                      </linearGradient>
                    </defs>
                    <XAxis dataKey="date" tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 10 }} axisLine={false} tickLine={false} />
                    <YAxis allowDecimals={false} width={34} tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 10 }} axisLine={false} tickLine={false} />
                    <Tooltip contentStyle={{ backgroundColor: 'hsl(var(--popover))', border: '1px solid hsl(var(--border))', borderRadius: '12px' }} labelStyle={{ color: 'hsl(var(--muted-foreground))' }} />
                    <Area type="monotone" dataKey="uploads" stroke="hsl(var(--primary))" fillOpacity={1} fill="url(#colorUploadsMob)" />
                  </AreaChart>
                </ResponsiveContainer>
              </div>

              <div className="sq-card">
                <h3 className="sq-card-head mb-4">
                  <PieChart className="h-4 w-4 text-white/40" />
                  Storage
                </h3>
                {storageMetrics?.totalStorage === -1 ? (
                  <div className="text-center py-4">
                    <div className="text-3xl font-bold text-foreground">{formatBytes(storageMetrics.usedStorage)}</div>
                    <div className="text-xs text-muted-foreground mt-1">Used Storage</div>
                    <Badge className="mt-2 bg-white/[0.06] text-white/60 border-white/10">Unlimited</Badge>
                  </div>
                ) : (
                  <ResponsiveContainer width="100%" height={150}>
                    <RechartsPieChart>
                      <Pie data={storageUsageData} cx="50%" cy="50%" innerRadius={40} outerRadius={60} dataKey="value">
                        {storageUsageData.map((entry, index) => (<Cell key={`cell-${index}`} fill={entry.color} />))}
                      </Pie>
                      <Tooltip formatter={(value) => formatBytes(value as number)} />
                    </RechartsPieChart>
                  </ResponsiveContainer>
                )}
              </div>
            </div>
          )}

          {activeTab === 'storage' && (
            <div className="space-y-4 animate-in fade-in duration-300">
              <div className="grid grid-cols-3 gap-2.5">
                {[
                  { label: 'Total', value: storageMetrics?.totalStorage === -1 ? '∞' : formatBytes(storageMetrics?.totalStorage || 0), color: 'text-foreground' },
                  { label: 'Used', value: formatBytes(storageMetrics?.usedStorage || 0), color: 'text-primary' },
                  { label: 'Free', value: storageMetrics?.availableStorage === -1 ? '∞' : formatBytes(storageMetrics?.availableStorage || 0), color: 'text-primary' },
                ].map(stat => (
                  <div key={stat.label} className="rounded-lg bg-card/50 border border-border p-3.5 text-center">
                    <div className={cn('text-lg font-bold', stat.color)}>{stat.value}</div>
                    <div className="text-[10px] uppercase tracking-wider text-muted-foreground/70 mt-0.5">{stat.label}</div>
                  </div>
                ))}
              </div>

              <div className="sq-card">
                <h3 className="sq-card-head mb-4">File Types</h3>
                <div className="space-y-3">
                  {fileTypeData.slice(0, 5).map((item, index) => (
                    <div key={item.name} className="flex items-center justify-between">
                      <div className="flex items-center gap-3">
                        <div className="h-2.5 w-2.5 rounded-full" style={{ backgroundColor: COLORS[index % COLORS.length] }} />
                        <span className="text-sm text-foreground/80 capitalize">{item.name}</span>
                      </div>
                      <span className="text-sm font-medium text-foreground">{item.value}</span>
                    </div>
                  ))}
                </div>
              </div>

              <div className="sq-card">
                <h3 className="sq-card-head mb-4">Storage by Type</h3>
                <ResponsiveContainer width="100%" height={200}>
                  <BarChart data={storageByTypeData}>
                    <XAxis dataKey="name" tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 10 }} axisLine={false} />
                    <YAxis tickFormatter={(value) => formatBytes(value)} tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 10 }} axisLine={false} />
                    <Tooltip formatter={(value) => formatBytes(value as number)} contentStyle={{ backgroundColor: 'hsl(var(--popover))', border: '1px solid hsl(var(--border))', borderRadius: '12px' }} />
                    <Bar dataKey="value" fill="hsl(var(--primary))" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </div>
          )}

          {activeTab === 'activity' && (
            <div className="space-y-4 animate-in fade-in duration-300">
              <div className="grid grid-cols-2 gap-3">
                {[
                  { icon: Upload, label: 'Uploads', value: activityMetrics?.uploads || 0, border: 'border-border/60', iconColor: 'text-muted-foreground' },
                  { icon: Download, label: 'Downloads', value: activityMetrics?.downloads || 0, border: 'border-border/60', iconColor: 'text-muted-foreground' },
                  { icon: Share2, label: 'Shares', value: activityMetrics?.shares || 0, border: 'border-border/60', iconColor: 'text-muted-foreground' },
                  { icon: Eye, label: 'Views', value: activityMetrics?.views || 0, border: 'border-border/60', iconColor: 'text-muted-foreground' },
                ].map(stat => {
                  const StatIcon = stat.icon;
                  return (
                    <div key={stat.label} className={cn('relative overflow-hidden rounded-lg p-4 border', stat.border)}>
                      <div className="absolute -top-3 -right-3 w-16 h-16 bg-card/50 rounded-full blur-xl" />
                      <div className="relative z-10">
                        <StatIcon className={cn('h-5 w-5 mb-2', stat.iconColor)} />
                        <div className="text-2xl font-bold text-foreground">{stat.value}</div>
                        <div className="text-[10px] uppercase tracking-wider text-muted-foreground/70 mt-0.5">{stat.label}</div>
                      </div>
                    </div>
                  );
                })}
              </div>

              <div className="sq-card">
                <h3 className="sq-card-head mb-4">Popular Files</h3>
                <div className="space-y-2">
                  {activityMetrics?.popularFiles.slice(0, 5).map((file, index) => (
                    <div key={index} className="flex items-center justify-between p-3 rounded-xl bg-card/50 border border-border/60">
                      <div className="flex-1 min-w-0">
                        <p className="text-sm font-medium text-foreground truncate">{file.name}</p>
                        <p className="text-xs text-muted-foreground/70">{file.views} views &bull; {file.downloads} downloads</p>
                      </div>
                      <span className="inline-flex items-center rounded-full bg-card/50 px-2.5 py-0.5 text-xs text-muted-foreground">{file.views + file.downloads}</span>
                    </div>
                  ))}
                </div>
              </div>

              <div className="sq-card">
                <h3 className="sq-card-head mb-4">Access Patterns (24h)</h3>
                <ResponsiveContainer width="100%" height={150}>
                  <BarChart data={activityMetrics?.accessPatterns || []}>
                    <XAxis dataKey="hour" tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 10 }} axisLine={false} />
                    <YAxis tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 10 }} axisLine={false} />
                    <Tooltip contentStyle={{ backgroundColor: 'hsl(var(--popover))', border: '1px solid hsl(var(--border))', borderRadius: '12px' }} />
                    <Bar dataKey="activity" fill="hsl(var(--primary))" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </div>
          )}

          {activeTab === 'performance' && (
            <div className="space-y-4 animate-in fade-in duration-300">
              <div className="grid grid-cols-2 gap-3">
                {[
                  { icon: Gauge, label: 'API Response', value: performanceMetrics && performanceMetrics.apiResponseMs >= 0 ? `${performanceMetrics.apiResponseMs} ms` : '—' },
                  { icon: Upload, label: 'Uploaded · 30d', value: formatBytes(performanceMetrics?.uploadBytes30d || 0) },
                  { icon: Download, label: 'Share Downloads', value: `${performanceMetrics?.shareDownloads || 0}` },
                  { icon: Share2, label: 'Active Shares', value: `${performanceMetrics?.activeShares || 0}` },
                ].map(stat => {
                  const StatIcon = stat.icon;
                  return (
                    <div key={stat.label} className="relative overflow-hidden rounded-lg p-4 border border-border/60">
                      <div className="relative z-10">
                        <StatIcon className="h-5 w-5 mb-2 text-primary" />
                        <div className="text-lg font-bold text-foreground">{stat.value}</div>
                        <div className="text-[10px] uppercase tracking-wider text-muted-foreground/70 mt-0.5">{stat.label}</div>
                      </div>
                    </div>
                  );
                })}
              </div>

              <div className="sq-card">
                <h3 className="sq-card-head mb-4">
                  <Wifi className="h-4 w-4 text-primary" />
                  System Health
                </h3>
                <div className="space-y-2">
                  {[
                    ['Overall Status', performanceMetrics?.systemHealth || 'Unknown', true],
                    ['API Response', performanceMetrics && performanceMetrics.apiResponseMs >= 0 ? `${performanceMetrics.apiResponseMs}ms` : 'Unreachable', false],
                    ['Active Shares', `${performanceMetrics?.activeShares || 0}`, false],
                  ].map(([label, value, isHealth]) => (
                    <div key={label as string} className="flex items-center justify-between py-2 px-3 rounded-xl bg-card/50">
                      <span className="text-sm text-muted-foreground/80">{label as string}</span>
                      {isHealth ? (
                        <span className={cn(
                          'inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium',
                          value === 'excellent' || value === 'good' ? 'bg-white/8 text-white/70' :
                          value === 'fair' ? 'bg-white/6 text-white/55' :
                          'bg-[rgba(229,121,111,.14)] text-[rgba(229,121,111,.9)]'
                        )}>{value as string}</span>
                      ) : (
                        <span className="text-sm font-medium text-foreground">{value as string}</span>
                      )}
                    </div>
                  ))}
                </div>
              </div>

            <div className="sq-card">
              <h3 className="sq-card-head mb-4">Upload Volume · 14 days</h3>
              <ResponsiveContainer width="100%" height={150}>
                <RechartsLineChart data={performanceMetrics?.bandwidthUsage || []}>
                  <XAxis dataKey="date" tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 10 }} axisLine={false} />
                  <YAxis tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 10 }} axisLine={false} />
                  <Tooltip formatter={(value) => `${value} MB`} contentStyle={{ backgroundColor: 'hsl(var(--popover))', border: '1px solid hsl(var(--border))', borderRadius: '12px' }} />
                  <Line type="monotone" dataKey="uploadMB" name="Uploaded" stroke="hsl(var(--primary))" strokeWidth={2} dot={false} />
                </RechartsLineChart>
              </ResponsiveContainer>
            </div>
            </div>
          )}

          <div className="sq-card flex items-start gap-3 !py-3.5">
            <HardDrive className="mt-0.5 h-4 w-4 flex-shrink-0 text-white/35" />
            <div>
              <h4 className="text-[12.5px] font-medium text-white/80">End-to-end encrypted</h4>
              <p className="mt-0.5 font-mono text-[11px] text-white/35">Encrypted at rest and in transit. Capacity is not metered.</p>
            </div>
          </div>
        </div>
      </div>
    );
  }

  // Desktop UI
  return (
    <div className="sq-page">
      <TabHeader
        title="Analytics"
        subtitle="Storage and activity across your workspace"
        actions={
          <button type="button" className="sq-btn" data-variant="chip" onClick={refreshAnalytics} disabled={refreshing}>
            <RefreshCw className={cn('h-3.5 w-3.5', refreshing && 'animate-spin')} />
            Refresh
          </button>
        }
      />

      <div className="sq-page-body">
      <div className="flex flex-col gap-5">
        <div className="sq-tabs" role="tablist" aria-label="Analytics sections">
          {[
            { value: 'overview', label: 'Overview' },
            { value: 'storage', label: 'Storage' },
            { value: 'activity', label: 'Activity' },
            { value: 'performance', label: 'Performance' },
          ].map(t => (
            <button
              key={t.value}
              type="button"
              role="tab"
              aria-selected={activeTab === t.value}
              aria-pressed={activeTab === t.value}
              onClick={() => setActiveTab(t.value)}
            >
              {t.label}
            </button>
          ))}
        </div>

        {activeTab === 'overview' && (
        <div className="space-y-5" role="tabpanel">
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-3">
            <MetricCard title="Total Files" value={storageMetrics?.fileCount || 0} change={activityMetrics?.filesGrowth ?? 0} icon={<BarChart3 className="h-4 w-4" />} />
            <MetricCard title="Storage Used" value={formatBytes(storageMetrics?.usedStorage || 0)} change={storageMetrics?.storageGrowth || 0} icon={<HardDrive className="h-4 w-4" />} />
            <MetricCard title="Total Views" value={activityMetrics?.views || 0} icon={<Eye className="h-4 w-4" />} />
            <MetricCard title="Downloads" value={activityMetrics?.downloads || 0} icon={<Download className="h-4 w-4" />} />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
            <div className="sq-card">
              <h3 className="sq-card-head mb-4">
                <Activity className="h-4 w-4 text-white/40" />
                Activity Over Time
              </h3>
              <ResponsiveContainer width="100%" height={300}>
                <AreaChart data={activityMetrics?.dailyActivity || []}>
                  <defs>
                      <linearGradient id="colorUploadsD" x1="0" y1="0" x2="0" y2="1">
                        <stop offset="5%" stopColor="hsl(var(--primary))" stopOpacity={0.3}/>
                        <stop offset="95%" stopColor="hsl(var(--primary))" stopOpacity={0}/>
                      </linearGradient>
                  </defs>
                  <CartesianGrid strokeDasharray="3 3" stroke="hsl(var(--border) / 0.6)" />
                  <XAxis
                    dataKey="date"
                    tickFormatter={(v: string) => {
                      const d = new Date(v);
                      return Number.isNaN(d.getTime())
                        ? v
                        : d.toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
                    }}
                    tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 11 }}
                    axisLine={false}
                    tickLine={false}
                  />
                  <YAxis allowDecimals={false} width={34} tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 11 }} axisLine={false} tickLine={false} />
                  <Tooltip contentStyle={{ backgroundColor: 'hsl(var(--popover))', border: '1px solid hsl(var(--border))', borderRadius: '12px' }} />
                  <Area type="monotone" dataKey="uploads" stackId="1" stroke="hsl(var(--primary))" fill="hsl(var(--primary))" fillOpacity={0.1} />
                  <Area type="monotone" dataKey="downloads" stackId="1" stroke="hsl(var(--primary) / 0.55)" fill="hsl(var(--primary) / 0.55)" fillOpacity={0.1} />
                  <Area type="monotone" dataKey="views" stackId="1" stroke="hsl(var(--primary) / 0.28)" fill="hsl(var(--primary) / 0.28)" fillOpacity={0.1} />
                </AreaChart>
              </ResponsiveContainer>
            </div>

            <div className="sq-card">
              <h3 className="sq-card-head mb-4">
                <PieChart className="h-4 w-4 text-white/40" />
                Storage Distribution
              </h3>
              <div className="mb-4 flex items-baseline justify-between gap-3">
                <span className="sq-stat-value !mt-0">{formatBytes(storageMetrics?.usedStorage || 0)}</span>
                <span className="font-mono text-[10px] uppercase tracking-[.08em] text-white/35">
                  {storageMetrics?.totalStorage === -1 ? 'no limit' : `of ${formatBytes(storageMetrics?.totalStorage || 0)}`}
                </span>
              </div>
              <ul className="space-y-3 pb-1">
                {fileTypeBreakdown.map((row) => (
                  <li key={row.name}>
                    <div className="flex items-baseline justify-between gap-3">
                      <span className="truncate text-[12.5px] text-white/70">{row.name}</span>
                      <span className="flex-none font-mono text-[11px] tabular-nums text-white/40">
                        {row.count} · {formatBytes(row.bytes)}
                      </span>
                    </div>
                    <div className="mt-1.5 h-[3px] overflow-hidden rounded-full bg-white/[0.06]">
                      <div
                        className="h-full rounded-full"
                        style={{ width: `${row.share}%`, background: 'rgba(245,245,247,.62)' }}
                      />
                    </div>
                  </li>
                ))}
                {!fileTypeBreakdown.length && (
                  <li className="font-mono text-[11px] uppercase tracking-[.08em] text-white/25">no files yet</li>
                )}
              </ul>
              {storageMetrics?.totalStorage !== -1 && (
                <ResponsiveContainer width="100%" height={300}>
                  <RechartsPieChart>
                    <Pie data={storageUsageData} cx="50%" cy="50%" labelLine={false} label={({ name, percent }) => `${name} ${(percent * 100).toFixed(0)}%`} outerRadius={80} dataKey="value">
                      {storageUsageData.map((entry, index) => (<Cell key={`cell-${index}`} fill={entry.color} />))}
                    </Pie>
                    <Tooltip formatter={(value) => formatBytes(value as number)} />
                  </RechartsPieChart>
                </ResponsiveContainer>
              )}
            </div>
          </div>
        </div>
        )}

        {activeTab === 'storage' && (
        <div className="space-y-5" role="tabpanel">
          <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
            <MetricCard title="Total Storage" value={storageMetrics?.totalStorage === -1 ? "Unlimited" : formatBytes(storageMetrics?.totalStorage || 0)} icon={<HardDrive className="h-4 w-4" />} />
            <MetricCard title="Used Storage" value={formatBytes(storageMetrics?.usedStorage || 0)} change={storageMetrics?.storageGrowth || 0} icon={<BarChart3 className="h-4 w-4" />} />
            <MetricCard title="Available Storage" value={storageMetrics?.availableStorage === -1 ? "Unlimited" : formatBytes(storageMetrics?.availableStorage || 0)} icon={<CheckCircle className="h-4 w-4" />} />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
            <div className="sq-card">
              <h3 className="sq-card-head mb-4">File Types Distribution</h3>
              <ResponsiveContainer width="100%" height={300}>
                <RechartsPieChart>
                  <Pie data={fileTypeData} cx="50%" cy="50%" labelLine={false} label={({ name, value }) => `${name}: ${value}`} outerRadius={80} dataKey="value">
                    {fileTypeData.map((entry, index) => (<Cell key={`cell-${index}`} fill={COLORS[index % COLORS.length]} />))}
                  </Pie>
                  <Tooltip contentStyle={{ backgroundColor: 'hsl(var(--popover))', border: '1px solid hsl(var(--border))', borderRadius: '12px' }} />
                </RechartsPieChart>
              </ResponsiveContainer>
            </div>
            <div className="sq-card">
              <h3 className="sq-card-head mb-4">Storage by File Type</h3>
              <ResponsiveContainer width="100%" height={300}>
                <BarChart data={storageByTypeData}>
                  <CartesianGrid strokeDasharray="3 3" stroke="hsl(var(--border) / 0.6)" />
                  <XAxis dataKey="name" tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 11 }} axisLine={false} />
                  <YAxis tickFormatter={(value) => formatBytes(value)} tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 11 }} axisLine={false} />
                  <Tooltip formatter={(value) => formatBytes(value as number)} contentStyle={{ backgroundColor: 'hsl(var(--popover))', border: '1px solid hsl(var(--border))', borderRadius: '12px' }} />
                  <Bar dataKey="value" fill="hsl(var(--primary))" radius={[4,4,0,0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>
        </div>
        )}

        {activeTab === 'activity' && (
        <div className="space-y-5" role="tabpanel">
          <div className="grid grid-cols-1 md:grid-cols-4 gap-3">
            <MetricCard title="Uploads" value={activityMetrics?.uploads || 0} change={activityMetrics?.filesGrowth ?? 0} icon={<Upload className="h-4 w-4" />} />
            <MetricCard title="Downloads" value={activityMetrics?.downloads || 0} icon={<Download className="h-4 w-4" />} />
            <MetricCard title="Shares" value={activityMetrics?.shares || 0} icon={<Share2 className="h-4 w-4" />} />
            <MetricCard title="Views" value={activityMetrics?.views || 0} icon={<Eye className="h-4 w-4" />} />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
            <div className="sq-card">
              <h3 className="sq-card-head mb-4">Access Patterns (24h)</h3>
              <ResponsiveContainer width="100%" height={300}>
                <BarChart data={activityMetrics?.accessPatterns || []}>
                  <CartesianGrid strokeDasharray="3 3" stroke="hsl(var(--border) / 0.6)" />
                  <XAxis dataKey="hour" tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 11 }} axisLine={false} />
                  <YAxis tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 11 }} axisLine={false} />
                  <Tooltip contentStyle={{ backgroundColor: 'hsl(var(--popover))', border: '1px solid hsl(var(--border))', borderRadius: '12px' }} />
                  <Bar dataKey="activity" fill="hsl(var(--primary))" radius={[4,4,0,0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
            <div className="sq-card">
              <h3 className="sq-card-head mb-4">Popular Files</h3>
              <div className="space-y-2">
                {activityMetrics?.popularFiles.slice(0, 5).map((file, index) => (
                  <div key={index} className="flex items-center justify-between p-3 rounded-xl bg-card/50 border border-border/60">
                    <div className="flex-1 min-w-0">
                      <p className="text-sm font-medium text-foreground truncate">{file.name}</p>
                      <p className="text-xs text-muted-foreground/70">{file.views} views &bull; {file.downloads} downloads</p>
                    </div>
                    <span className="inline-flex items-center rounded-full bg-card/50 px-2.5 py-0.5 text-xs text-muted-foreground">{file.views + file.downloads}</span>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
        )}

        {activeTab === 'performance' && (
        <div className="space-y-5" role="tabpanel">
          <div className="grid grid-cols-1 md:grid-cols-4 gap-3">
            <MetricCard title="API Response" value={performanceMetrics && performanceMetrics.apiResponseMs >= 0 ? `${performanceMetrics.apiResponseMs} ms` : '—'} icon={<Gauge className="h-4 w-4" />} />
            <MetricCard title="Uploaded · 30d" value={formatBytes(performanceMetrics?.uploadBytes30d || 0)} icon={<Upload className="h-4 w-4" />} />
            <MetricCard title="Share Downloads" value={performanceMetrics?.shareDownloads || 0} icon={<Download className="h-4 w-4" />} />
            <MetricCard title="Active Shares" value={performanceMetrics?.activeShares || 0} icon={<Share2 className="h-4 w-4" />} />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
            <div className="sq-card">
              <h3 className="sq-card-head mb-4">
                <Wifi className="h-4 w-4 text-white/40" />
                System Health
              </h3>
              <div className="space-y-3">
                {[
                  ['Overall Health', performanceMetrics?.systemHealth || 'Unknown', true],
                  ['API Response', performanceMetrics && performanceMetrics.apiResponseMs >= 0 ? `${performanceMetrics.apiResponseMs}ms` : 'Unreachable', false],
                  ['Active Shares', `${performanceMetrics?.activeShares || 0}`, false],
                  ['Share Downloads', `${performanceMetrics?.shareDownloads || 0}`, false],
                ].map(([label, value, isBadge]) => (
                  <div key={label as string} className="flex items-center justify-between py-2 px-3 rounded-xl bg-card/50">
                    <span className="text-sm text-muted-foreground/80">{label as string}</span>
                    {isBadge ? (
                      <span className={cn(
                        'inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium',
                        value === 'excellent' || value === 'good' ? 'bg-white/8 text-white/70' :
                        value === 'fair' ? 'bg-white/6 text-white/55' :
                        'bg-[rgba(229,121,111,.14)] text-[rgba(229,121,111,.9)]'
                      )}>{value as string}</span>
                    ) : (
                      <span className="text-sm font-medium text-foreground">{value as string}</span>
                    )}
                  </div>
                ))}
              </div>
            </div>
            <div className="sq-card">
              <h3 className="sq-card-head mb-4">Upload Volume · 14 days</h3>
              <ResponsiveContainer width="100%" height={300}>
                <RechartsLineChart data={performanceMetrics?.bandwidthUsage || []}>
                  <CartesianGrid strokeDasharray="3 3" stroke="hsl(var(--border) / 0.6)" />
                  <XAxis dataKey="date" tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 11 }} axisLine={false} />
                  <YAxis tickFormatter={(value) => `${value} MB`} tick={{ fill: 'hsl(var(--muted-foreground) / 0.55)', fontSize: 11 }} axisLine={false} />
                  <Tooltip formatter={(value) => `${value} MB`} contentStyle={{ backgroundColor: 'hsl(var(--popover))', border: '1px solid hsl(var(--border))', borderRadius: '12px' }} />
                  <Line type="monotone" dataKey="uploadMB" name="Uploaded" stroke="hsl(var(--primary))" strokeWidth={2} dot={false} />
                </RechartsLineChart>
              </ResponsiveContainer>
            </div>
          </div>
        </div>
        )}
      </div>

      </div>

      <div className="sq-card" style={{ display: 'flex', alignItems: 'flex-start', gap: 12 }}>
        <ShieldCheck className="h-4 w-4 shrink-0 text-white/35" />
        <div>
          <h4 className="sq-card-head">End-to-end encrypted</h4>
          <p className="sq-row-meta" style={{ marginTop: 4 }}>
            <span>Encrypted at rest and in transit. Capacity is not metered on any plan.</span>
          </p>
        </div>
      </div>
    </div>
  );
};

export default AnalyticsDashboard;