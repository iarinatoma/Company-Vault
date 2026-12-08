import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { AccessRequest, CreateAccessRequestInput } from '@app/vaults/models/access-request';

/** Thin HTTP layer for `/api/v1/access-requests` (spec 4.4: a user asks, whoever manages it decides). */
@Injectable({ providedIn: 'root' })
export class AccessRequestsClient {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).baseUrl}/api/v1/access-requests`;

  /** The caller's own requests, newest first. */
  mine(): Observable<AccessRequest[]> {
    return this.http.get<AccessRequest[]>(`${this.url}/mine`);
  }

  create(input: CreateAccessRequestInput): Observable<AccessRequest> {
    return this.http.post<AccessRequest>(this.url, input);
  }

  withdraw(requestId: string): Observable<AccessRequest> {
    return this.http.post<AccessRequest>(`${this.url}/${encodeURIComponent(requestId)}/withdraw`, {});
  }

  /** The open requests about a vault that the caller may decide (empty for everyone else). */
  pending(vaultId: string): Observable<AccessRequest[]> {
    return this.http.get<AccessRequest[]>(`${this.url}/vaults/${encodeURIComponent(vaultId)}`);
  }

  approve(requestId: string): Observable<AccessRequest> {
    return this.http.post<AccessRequest>(`${this.url}/${encodeURIComponent(requestId)}/approve`, {});
  }

  deny(requestId: string): Observable<AccessRequest> {
    return this.http.post<AccessRequest>(`${this.url}/${encodeURIComponent(requestId)}/deny`, {});
  }
}
