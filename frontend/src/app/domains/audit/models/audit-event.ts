export type AuditAction =
  | 'LOGIN'
  | 'LOGIN_FAILED'
  | 'LOGOUT'
  | 'SECRET_VIEWED'
  | 'SECRET_COPIED'
  | 'SECRET_CREATED'
  | 'SECRET_UPDATED'
  | 'SECRET_MOVED'
  | 'SECRET_DELETED'
  | 'SHARED'
  | 'SHARE_LINK_REVOKED'
  | 'SHARE_LINK_REDEEMED'
  | 'PERMISSION_CHANGED'
  | 'VAULT_CREATED'
  | 'VAULT_UPDATED'
  | 'VAULT_ARCHIVED'
  | 'VAULT_DELETED'
  | 'USER_CREATED'
  | 'USER_UPDATED'
  | 'USER_DELETED'
  | 'EXPORT'
  | 'ADMIN_ACTION';

export interface AuditEvent {
  readonly id: string;
  readonly at: string;
  readonly actorId: string | null;
  readonly actorEmail: string | null;
  readonly action: AuditAction;
  readonly targetType: 'VAULT' | 'PROJECT' | 'FOLDER' | 'SECRET' | null;
  readonly targetId: string | null;
  readonly projectId: string | null;
  readonly ipAddress: string | null;
  readonly userAgent: string | null;
  readonly details: string | null;
}
