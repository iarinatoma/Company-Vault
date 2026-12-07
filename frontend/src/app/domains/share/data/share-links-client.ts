import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { SecretFields } from '@app/secrets/models/secret';
import { normalizeFields, toSecretType } from '@app/secrets/util/secret-fields';
import { CreatedShareLink, SharedSecret, ShareLink, ShareLinkInput } from '@app/share/models/share-link';

/** The backend's `SharedSecretResponse` before the type and fields are normalized. */
type SharedSecretResponse = Omit<SharedSecret, 'type' | 'fields'> & {
  readonly type: string;
  readonly fields?: Partial<SecretFields> | null;
};

/**
 * Thin HTTP layer for one-time share links: create, list and revoke under
 * `/api/v1/vaults/{vaultId}/secrets/{secretId}/share-links` (MANAGE on the vault), and the public
 * `/api/v1/share-links/redeem` that opens a link without an account.
 */
@Injectable({ providedIn: 'root' })
export class ShareLinksClient {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(APP_CONFIG).baseUrl;

  private url(vaultId: string, secretId: string): string {
    return `${this.baseUrl}/api/v1/vaults/${encodeURIComponent(vaultId)}/secrets/${encodeURIComponent(secretId)}/share-links`;
  }

  create(vaultId: string, secretId: string, input: ShareLinkInput): Observable<CreatedShareLink> {
    return this.http.post<CreatedShareLink>(this.url(vaultId, secretId), input);
  }

  list(vaultId: string, secretId: string): Observable<ShareLink[]> {
    return this.http.get<ShareLink[]>(this.url(vaultId, secretId));
  }

  revoke(vaultId: string, secretId: string, linkId: string): Observable<void> {
    return this.http.delete<void>(`${this.url(vaultId, secretId)}/${encodeURIComponent(linkId)}`);
  }

  /** Opens a link and uses up one view. The token goes in the body, never in the URL. */
  redeem(token: string): Observable<SharedSecret> {
    return this.http
      .post<SharedSecretResponse>(`${this.baseUrl}/api/v1/share-links/redeem`, { token })
      .pipe(
        map((response) => ({
          ...response,
          type: toSecretType(response.type),
          fields: normalizeFields(response.fields),
        })),
      );
  }
}
