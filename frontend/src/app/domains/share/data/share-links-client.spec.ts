import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { firstValueFrom } from 'rxjs';
import { provideTestBackend } from '@app-testing/test-backend';
import { ShareLinksClient } from './share-links-client';

const BASE = '/api/v1/vaults/v1/secrets/s1/share-links';
const REDEEM = '/api/v1/share-links/redeem';

describe('ShareLinksClient', () => {
  let client: ShareLinksClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestBackend() });
    client = TestBed.inject(ShareLinksClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('creates, lists and revokes the links of a secret', async () => {
    const created = firstValueFrom(client.create('v1', 's1', { expiresInMinutes: 60, maxViews: 2 }));
    const post = http.expectOne(BASE);
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toEqual({ expiresInMinutes: 60, maxViews: 2 });
    post.flush({ id: 'l1', token: 'tok-123', expiresAt: '2026-12-07T11:00:00Z', maxViews: 2 });
    expect((await created).token).toBe('tok-123');

    const listed = firstValueFrom(client.list('v1', 's1'));
    const get = http.expectOne(BASE);
    expect(get.request.method).toBe('GET');
    get.flush([]);
    expect(await listed).toEqual([]);

    const revoked = firstValueFrom(client.revoke('v1', 's1', 'l1'));
    const del = http.expectOne(`${BASE}/l1`);
    expect(del.request.method).toBe('DELETE');
    del.flush(null);
    await revoked;
  });

  it('opens a link with the token in the body, never in the URL', async () => {
    const opened = firstValueFrom(client.redeem('tok-123'));
    const post = http.expectOne(REDEEM);
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toEqual({ token: 'tok-123' });
    expect(post.request.urlWithParams).not.toContain('tok-123');
    post.flush({
      name: 'Wi-Fi Office',
      type: 'LOGIN',
      value: 'office-wifi',
      fields: { username: 'guest' },
      expiresAt: '2026-12-08T10:00:00Z',
      remainingViews: 0,
    });

    expect(await opened).toEqual({
      name: 'Wi-Fi Office',
      type: 'LOGIN',
      value: 'office-wifi',
      fields: { username: 'guest', url: null, customFields: [] },
      expiresAt: '2026-12-08T10:00:00Z',
      remainingViews: 0,
    });
  });
});
