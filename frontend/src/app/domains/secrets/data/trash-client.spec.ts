import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { firstValueFrom } from 'rxjs';
import { provideTestBackend } from '@app-testing/test-backend';
import { TrashClient } from './trash-client';

const BASE = '/api/v1/vaults/v1/trash';

describe('TrashClient', () => {
  let client: TrashClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestBackend() });
    client = TestBed.inject(TrashClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists the trash of a vault', async () => {
    const listed = firstValueFrom(client.list('v1'));
    const get = http.expectOne(BASE);
    expect(get.request.method).toBe('GET');
    get.flush([]);
    expect(await listed).toEqual([]);
  });

  it('restores a secret and deletes one for good', async () => {
    const restored = firstValueFrom(client.restore('v1', 's1'));
    const post = http.expectOne(`${BASE}/s1/restore`);
    expect(post.request.method).toBe('POST');
    post.flush(null);
    await restored;

    const deleted = firstValueFrom(client.deleteForGood('v1', 's1'));
    const del = http.expectOne(`${BASE}/s1`);
    expect(del.request.method).toBe('DELETE');
    del.flush(null);
    await deleted;
  });
});
