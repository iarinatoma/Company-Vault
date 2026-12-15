import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { TrashedSecret } from '@app/secrets/models/trashed-secret';

/**
 * Thin HTTP layer for `/api/v1/vaults/{vaultId}/trash`: list the deleted secrets of a vault,
 * restore one or delete it for good. The backend allows it only with MANAGE on the vault.
 */
@Injectable({ providedIn: 'root' })
export class TrashClient {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(APP_CONFIG).baseUrl;

  private url(vaultId: string): string {
    return `${this.baseUrl}/api/v1/vaults/${encodeURIComponent(vaultId)}/trash`;
  }

  list(vaultId: string): Observable<TrashedSecret[]> {
    return this.http.get<TrashedSecret[]>(this.url(vaultId));
  }

  restore(vaultId: string, secretId: string): Observable<void> {
    return this.http.post<void>(`${this.url(vaultId)}/${encodeURIComponent(secretId)}/restore`, null);
  }

  deleteForGood(vaultId: string, secretId: string): Observable<void> {
    return this.http.delete<void>(`${this.url(vaultId)}/${encodeURIComponent(secretId)}`);
  }
}
