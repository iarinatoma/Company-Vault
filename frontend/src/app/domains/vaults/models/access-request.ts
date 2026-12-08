import { AccessLevel, ResourceType } from '@app/shared/auth/models/access';

/** Where an access request stands (same names as the backend's AccessRequestStatus). */
export type AccessRequestStatus = 'PENDING' | 'APPROVED' | 'DENIED' | 'WITHDRAWN';

/** Shape of the backend's `AccessRequestResponse`: who asks for what, why, until when, and where it stands. */
export interface AccessRequest {
  readonly id: string;
  readonly requesterId: string;
  readonly requesterEmail: string;
  readonly resourceType: ResourceType;
  readonly resourceId: string;
  readonly vaultId: string;
  readonly vaultName: string;
  /** Set when the request is about a folder of the vault. */
  readonly folderName: string | null;
  readonly accessLevel: AccessLevel;
  readonly reason: string | null;
  /** The requested end of the access (ISO instant); null asks for access without an end. */
  readonly until: string | null;
  readonly status: AccessRequestStatus;
  readonly createdAt: string;
  readonly decidedAt: string | null;
}

/** A new request: more on the vault one is in, or a level on one of its folders. */
export interface CreateAccessRequestInput {
  readonly resourceType: 'VAULT' | 'FOLDER';
  readonly resourceId: string;
  readonly accessLevel: AccessLevel;
  readonly reason: string | null;
  readonly until: string | null;
}
