import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { firstValueFrom } from 'rxjs';
import { provideTestBackend } from '@app-testing/test-backend';
import { EMPTY_FIELDS } from '@app/secrets/models/secret';
import { SecretVersionsClient } from './secret-versions-client';

const BASE = '/api/v1/vaults/v1/secrets/s1/versions';

describe('SecretVersionsClient', () => {
  let client: SecretVersionsClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestBackend() });
    client = TestBed.inject(SecretVersionsClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists the earlier versions of a secret', async () => {
    const listed = firstValueFrom(client.list('v1', 's1'));
    const get = http.expectOne(BASE);
    expect(get.request.method).toBe('GET');
    get.flush([]);
    expect(await listed).toEqual([]);
  });

  it('opens one version with its fields and restores one', async () => {
    const opened = firstValueFrom(client.reveal('v1', 's1', 'ver1'));
    const get = http.expectOne(`${BASE}/ver1/value`);
    expect(get.request.method).toBe('GET');
    get.flush({ value: 'old-pass', fields: null });
    expect(await opened).toEqual({ value: 'old-pass', fields: EMPTY_FIELDS });

    const restored = firstValueFrom(client.restore('v1', 's1', 'ver1'));
    const post = http.expectOne(`${BASE}/ver1/restore`);
    expect(post.request.method).toBe('POST');
    post.flush(null);
    await restored;
  });
});
