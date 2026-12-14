export type AdminRoleName =
  | 'SUPER_ADMIN'
  | 'RECRUITMENT_MANAGER'
  | 'VERIFICATION_OFFICER'
  | 'NEWS_EDITOR'
  | 'RESULT_EDITOR'
  | 'TRANSLATOR'
  | 'SUPPORT_AGENT'
  | 'ANALYST';

export interface AdminSessionUser {
  id: string;
  email: string;
  displayName: string;
  roleName: AdminRoleName;
  permissions: string[];
}

export interface AdminNavModule {
  slug: string;
  href: string;
  label: string;
  group: 'Intelligence' | 'Verification & Content' | 'Operations' | 'Governance';
  requiredPermission?: string;
}

export const ADMIN_NAV_MODULES: AdminNavModule[] = [
  { slug: 'overview', href: '/', label: 'Overview Dashboard', group: 'Intelligence' },
  { slug: 'exam-discovery', href: '/exam-discovery', label: 'Automatic Exam Discovery', group: 'Intelligence', requiredPermission: 'recruitment:read' },
  { slug: 'sources', href: '/sources', label: 'Source Registry', group: 'Intelligence', requiredPermission: 'source:ingest' },
  { slug: 'source-health', href: '/source-health', label: 'Source Health Monitoring', group: 'Intelligence', requiredPermission: 'source:ingest' },
  { slug: 'active-collectors', href: '/sources?filter=active', label: 'Active Collectors', group: 'Intelligence', requiredPermission: 'source:ingest' },
  { slug: 'failed-collectors', href: '/sources?filter=failed', label: 'Failed Collectors', group: 'Intelligence', requiredPermission: 'source:ingest' },
  { slug: 'discovered', href: '/discovered', label: 'Newly Discovered Notices', group: 'Intelligence', requiredPermission: 'recruitment:read' },
  { slug: 'documents', href: '/documents', label: 'Document Processing', group: 'Intelligence', requiredPermission: 'source:ingest' },
  { slug: 'ai-extraction', href: '/ai-extraction', label: 'AI Extraction', group: 'Intelligence', requiredPermission: 'source:ingest' },

  { slug: 'verification', href: '/verification', label: 'Verification Queue', group: 'Verification & Content', requiredPermission: 'recruitment:verify' },
  { slug: 'recruitments', href: '/recruitments', label: 'Recruitment Management', group: 'Verification & Content', requiredPermission: 'recruitment:read' },
  { slug: 'news', href: '/news', label: 'News Management', group: 'Verification & Content', requiredPermission: 'news:read' },
  { slug: 'admit-cards', href: '/admit-cards', label: 'Admit Card Management', group: 'Verification & Content', requiredPermission: 'news:read' },
  { slug: 'results', href: '/results', label: 'Results Management', group: 'Verification & Content', requiredPermission: 'news:read' },
  { slug: 'answer-keys', href: '/answer-keys', label: 'Answer Key Management', group: 'Verification & Content', requiredPermission: 'news:read' },
  { slug: 'calendar', href: '/calendar', label: 'Exam Calendar', group: 'Verification & Content', requiredPermission: 'news:read' },

  { slug: 'states', href: '/states', label: 'State Management', group: 'Operations' },
  { slug: 'languages', href: '/languages', label: 'Language Management', group: 'Operations', requiredPermission: 'translation:read' },
  { slug: 'notifications', href: '/notifications', label: 'Notification Management', group: 'Operations', requiredPermission: 'news:write' },
  { slug: 'search-index', href: '/search-index', label: 'Search Index Management', group: 'Operations', requiredPermission: 'recruitment:read' },
  { slug: 'users', href: '/users', label: 'User Management', group: 'Operations', requiredPermission: 'user:read' },
  { slug: 'analytics', href: '/analytics', label: 'Analytics', group: 'Operations', requiredPermission: 'analytics:read' },

  { slug: 'audit-logs', href: '/audit-logs', label: 'Audit Logs', group: 'Governance', requiredPermission: 'audit:read' },
  { slug: 'settings', href: '/settings', label: 'System Settings', group: 'Governance', requiredPermission: '*' },
];

export function canAccessModule(
  user: Pick<AdminSessionUser, 'roleName' | 'permissions'> | null,
  mod: AdminNavModule,
): boolean {
  if (!mod.requiredPermission) return true;
  if (!user) return false;
  if (user.roleName === 'SUPER_ADMIN' || user.permissions.includes('*')) return true;
  return user.permissions.includes(mod.requiredPermission);
}
