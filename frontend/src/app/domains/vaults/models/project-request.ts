export type ProjectCreationRequestStatus = 'PENDING' | 'APPROVED' | 'DENIED' | 'WITHDRAWN';

export interface ProjectCreationRequest {
  readonly id: string;
  readonly requesterId: string;
  readonly requesterEmail: string;
  readonly name: string;
  readonly description: string | null;
  readonly reason: string | null;
  readonly status: ProjectCreationRequestStatus;
  readonly createdAt: string;
  readonly decidedAt: string | null;
  readonly createdVaultId: string | null;
}

export interface CreateProjectCreationRequestInput {
  readonly name: string;
  readonly description: string | null;
  readonly reason: string | null;
}
