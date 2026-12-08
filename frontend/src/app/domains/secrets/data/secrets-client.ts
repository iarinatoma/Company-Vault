import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import {
  MoveSecretInput,
  RevealedSecret,
  Secret,
  SecretAccess,
  SecretFields,
  SecretFilter,
  SecretInput,
} from '@app/secrets/models/secret';
import { normalizeFields } from '@app/secrets/util/secret-fields';

/** Thin HTTP layer for `/api/v1/vaults/{vaultId}/secrets`; the backend checks the access level on the vault. */
@Injectable({ providedIn: 'root' })
export class SecretsClient {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(APP_CONFIG).baseUrl;

  private url(vaultId: string): string {
    return `${this.baseUrl}/api/v1/vaults/${encodeURIComponent(vaultId)}/secrets`;
  }

  list(vaultId: string, filter?: SecretFilter): Observable<Secret[]> {
    let params = new HttpParams();
    if (filter?.q) params = params.set('q', filter.q);
    if (filter?.tag) params = params.set('tag', filter.tag);
    if (filter?.folderId) params = params.set('folderId', filter.folderId);
    if (filter?.rootOnly) params = params.set('rootOnly', 'true');
    return this.http.get<Secret[]>(this.url(vaultId), { params });
  }

  /** The decrypted value and type-specific fields, fetched only on an explicit "Show". */
  reveal(vaultId: string, secretId: string): Observable<RevealedSecret> {
    return this.http
      .get<{ value: string; fields?: Partial<SecretFields> | null }>(
        `${this.url(vaultId)}/${encodeURIComponent(secretId)}/value`,
      )
      .pipe(map((response) => ({ value: response.value, fields: normalizeFields(response.fields) })));
  }

  copy(vaultId: string, secretId: string): Observable<void> {
    return this.http.post<void>(
      `${this.url(vaultId)}/${encodeURIComponent(secretId)}/copy`,
      {},
    );
  }

  create(vaultId: string, input: SecretInput): Observable<Secret> {
    return this.http.post<Secret>(this.url(vaultId), input);
  }

  update(vaultId: string, secretId: string, input: SecretInput): Observable<Secret> {
    return this.http.put<Secret>(`${this.url(vaultId)}/${encodeURIComponent(secretId)}`, input);
  }

  move(vaultId: string, secretId: string, input: MoveSecretInput): Observable<Secret> {
    return this.http.post<Secret>(`${this.url(vaultId)}/${encodeURIComponent(secretId)}/move`, input);
  }

  delete(vaultId: string, secretId: string): Observable<void> {
    return this.http.delete<void>(`${this.url(vaultId)}/${encodeURIComponent(secretId)}`);
  }

  /** "Who has access to this secret?" — everyone who can see it, with level and source (MANAGE only). */
  access(vaultId: string, secretId: string): Observable<SecretAccess[]> {
    return this.http.get<SecretAccess[]>(`${this.url(vaultId)}/${encodeURIComponent(secretId)}/access`);
  }
}