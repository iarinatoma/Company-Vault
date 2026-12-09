import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { AccessLevel } from '@app/shared/auth/models/access';

export type AccessResourceType = 'VAULT' | 'FOLDER' | 'SECRET';

export interface UserAccessEntry {
  userId: string;
  email: string;
  level: AccessLevel;
  grantedOnType: AccessResourceType;
  grantedOnId: string;
  viaGroupId: string | null;
  viaGroupName: string | null;
  expiresAt: string | null;
  fallbackLevel: AccessLevel | null;
  directOnResource: boolean;
  canRevokeDirect: boolean;
  canBlockOverride: boolean;
}

export interface GroupAccessEntry {
  groupId: string;
  name: string;
  level: AccessLevel;
  grantedOnType: AccessResourceType;
  grantedOnId: string;
  expiresAt: string | null;
  fallbackLevel: AccessLevel | null;
  directOnResource: boolean;
  canRevokeDirect: boolean;
  canBlockOverride: boolean;
}

export interface BlockedOverrideEntry {
  principalType: 'USER' | 'GROUP';
  principalId: string;
  label: string;
}

export interface ResourceAccessOverviewResponse {
  resourceType: AccessResourceType;
  resourceId: string;
  users: UserAccessEntry[];
  groups: GroupAccessEntry[];
  overrides: BlockedOverrideEntry[];
}

/** HTTP client for `/api/v1/access/{resourceType}/{resourceId}` — unified "Who has access?" & immediate revocation. */
@Injectable({ providedIn: 'root' })
export class ResourceAccessClient {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(APP_CONFIG).baseUrl;

  private base(resourceType: AccessResourceType, resourceId: string): string {
    return `${this.baseUrl}/api/v1/access/${encodeURIComponent(resourceType)}/${encodeURIComponent(resourceId)}`;
  }

  overview(resourceType: AccessResourceType, resourceId: string): Observable<ResourceAccessOverviewResponse> {
    return this.http.get<ResourceAccessOverviewResponse>(this.base(resourceType, resourceId));
  }

  setUserAccess(
    resourceType: AccessResourceType,
    resourceId: string,
    userId: string,
    accessLevel: AccessLevel,
    expiresAt: string | null = null,
  ): Observable<void> {
    return this.http.put<void>(
      `${this.base(resourceType, resourceId)}/users/${encodeURIComponent(userId)}`,
      { accessLevel, expiresAt },
    );
  }

  revokeUserAccess(
    resourceType: AccessResourceType,
    resourceId: string,
    userId: string,
    blockInherited = false,
  ): Observable<void> {
    const params = new HttpParams().set('blockInherited', blockInherited);
    return this.http.delete<void>(
      `${this.base(resourceType, resourceId)}/users/${encodeURIComponent(userId)}`,
      { params },
    );
  }

  setGroupAccess(
    resourceType: AccessResourceType,
    resourceId: string,
    groupId: string,
    accessLevel: AccessLevel,
    expiresAt: string | null = null,
  ): Observable<void> {
    return this.http.put<void>(
      `${this.base(resourceType, resourceId)}/groups/${encodeURIComponent(groupId)}`,
      { accessLevel, expiresAt },
    );
  }

  revokeGroupAccess(
    resourceType: AccessResourceType,
    resourceId: string,
    groupId: string,
    blockInherited = false,
  ): Observable<void> {
    const params = new HttpParams().set('blockInherited', blockInherited);
    return this.http.delete<void>(
      `${this.base(resourceType, resourceId)}/groups/${encodeURIComponent(groupId)}`,
      { params },
    );
  }
}
