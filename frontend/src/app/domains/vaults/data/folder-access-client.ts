import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { AccessLevel } from '@app/shared/auth/models/access';
import { GroupOption, VaultGroupMember, VaultMember } from '@app/vaults/models/vault';

/** Thin HTTP layer for `/api/v1/vaults/{vaultId}/folders/{folderId}/members` — access on one folder. */
@Injectable({ providedIn: 'root' })
export class FolderAccessClient {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(APP_CONFIG).baseUrl;

  private url(vaultId: string, folderId: string): string {
    return `${this.baseUrl}/api/v1/vaults/${encodeURIComponent(vaultId)}/folders/${encodeURIComponent(folderId)}/members`;
  }

  users(vaultId: string, folderId: string): Observable<VaultMember[]> {
    return this.http.get<VaultMember[]>(this.url(vaultId, folderId));
  }

  addUser(vaultId: string, folderId: string, email: string, accessLevel: AccessLevel): Observable<VaultMember> {
    return this.http.post<VaultMember>(this.url(vaultId, folderId), { email, accessLevel });
  }

  updateUser(vaultId: string, folderId: string, userId: string, accessLevel: AccessLevel): Observable<VaultMember> {
    return this.http.put<VaultMember>(`${this.url(vaultId, folderId)}/${encodeURIComponent(userId)}`, { accessLevel });
  }

  removeUser(vaultId: string, folderId: string, userId: string): Observable<void> {
    return this.http.delete<void>(`${this.url(vaultId, folderId)}/${encodeURIComponent(userId)}`);
  }

  groups(vaultId: string, folderId: string): Observable<VaultGroupMember[]> {
    return this.http.get<VaultGroupMember[]>(`${this.url(vaultId, folderId)}/groups`);
  }

  groupOptions(vaultId: string, folderId: string): Observable<GroupOption[]> {
    return this.http.get<GroupOption[]>(`${this.url(vaultId, folderId)}/group-options`);
  }

  setGroupLevel(vaultId: string, folderId: string, groupId: string, accessLevel: AccessLevel): Observable<VaultGroupMember> {
    return this.http.put<VaultGroupMember>(
      `${this.url(vaultId, folderId)}/groups/${encodeURIComponent(groupId)}`,
      { accessLevel },
    );
  }

  removeGroup(vaultId: string, folderId: string, groupId: string): Observable<void> {
    return this.http.delete<void>(`${this.url(vaultId, folderId)}/groups/${encodeURIComponent(groupId)}`);
  }
}