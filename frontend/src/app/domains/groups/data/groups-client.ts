import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { Group, GroupInput, GroupMember } from '@app/groups/models/group';

/** Thin HTTP layer for `/api/v1/groups` — every endpoint is for administrators only. */
@Injectable({ providedIn: 'root' })
export class GroupsClient {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).baseUrl}/api/v1/groups`;

  list(): Observable<Group[]> {
    return this.http.get<Group[]>(this.url);
  }

  create(input: GroupInput): Observable<Group> {
    return this.http.post<Group>(this.url, input);
  }

  update(groupId: string, input: GroupInput): Observable<Group> {
    return this.http.put<Group>(`${this.url}/${encodeURIComponent(groupId)}`, input);
  }

  delete(groupId: string): Observable<void> {
    return this.http.delete<void>(`${this.url}/${encodeURIComponent(groupId)}`);
  }

  members(groupId: string): Observable<GroupMember[]> {
    return this.http.get<GroupMember[]>(`${this.url}/${encodeURIComponent(groupId)}/members`);
  }

  addMember(groupId: string, userId: string): Observable<GroupMember> {
    return this.http.post<GroupMember>(`${this.url}/${encodeURIComponent(groupId)}/members`, { userId });
  }

  removeMember(groupId: string, userId: string): Observable<void> {
    return this.http.delete<void>(
      `${this.url}/${encodeURIComponent(groupId)}/members/${encodeURIComponent(userId)}`,
    );
  }
}
