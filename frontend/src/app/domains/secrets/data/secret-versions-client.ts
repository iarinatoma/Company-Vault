import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { RevealedSecret, SecretFields } from '@app/secrets/models/secret';
import { SecretVersion } from '@app/secrets/models/secret-version';
import { normalizeFields } from '@app/secrets/util/secret-fields';

/**
 * Thin HTTP layer for `/api/v1/vaults/{vaultId}/secrets/{secretId}/versions`: list the earlier
 * versions and open one (READ on the secret), restore one (WRITE on the secret).
 */
@Injectable({ providedIn: 'root' })
export class SecretVersionsClient {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(APP_CONFIG).baseUrl;

  private url(vaultId: string, secretId: string): string {
    const vault = encodeURIComponent(vaultId);
    const secret = encodeURIComponent(secretId);
    return `${this.baseUrl}/api/v1/vaults/${vault}/secrets/${secret}/versions`;
  }

  list(vaultId: string, secretId: string): Observable<SecretVersion[]> {
    return this.http.get<SecretVersion[]>(this.url(vaultId, secretId));
  }

  /** The decrypted value and fields of one earlier version, fetched only on an explicit "Show". */
  reveal(vaultId: string, secretId: string, versionId: string): Observable<RevealedSecret> {
    return this.http
      .get<{ value: string; fields?: Partial<SecretFields> | null }>(
        `${this.url(vaultId, secretId)}/${encodeURIComponent(versionId)}/value`,
      )
      .pipe(map((response) => ({ value: response.value, fields: normalizeFields(response.fields) })));
  }

  restore(vaultId: string, secretId: string, versionId: string): Observable<void> {
    const url = `${this.url(vaultId, secretId)}/${encodeURIComponent(versionId)}/restore`;
    return this.http.post<void>(url, null);
  }
}
