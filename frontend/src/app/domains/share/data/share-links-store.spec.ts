import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideTestBackend } from '@app-testing/test-backend';
import { ShareLink } from '@app/share/models/share-link';
import { ShareLinksStore } from './share-links-store';

const tick = () => new Promise((resolve) => setTimeout(resolve));
const BASE = '/api/v1/vaults/v1/secrets/s1/share-links';

const LINK: ShareLink = {
  id: 'l1',
  createdAt: '2026-12-07T10:00:00Z',
  expiresAt: '2026-12-08T10:00:00Z',
  maxViews: 1,
  viewCount: 0,
  active: true,
};

describe('ShareLinksStore', () => {
  let store: ShareLinksStore;
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [ShareLinksStore, ...provideTestBackend()] });
    store = TestBed.inject(ShareLinksStore);
    http = TestBed.inject(HttpTestingController);

    const loaded = store.load('v1', 's1');
    http.expectOne(BASE).flush([]);
    await loaded;
  });

  afterEach(() => http.verify());

  async function createLink(): Promise<boolean> {
    const created = store.create({ expiresInMinutes: 1440, maxViews: 1 });
    const post = http.expectOne({ method: 'POST', url: BASE });
    expect(post.request.body).toEqual({ expiresInMinutes: 1440, maxViews: 1 });
    post.flush({ id: 'l1', token: 'tok-123', expiresAt: LINK.expiresAt, maxViews: 1 });
    await tick();
    http.expectOne({ method: 'GET', url: BASE }).flush([LINK]);
    return created;
  }

  it('creates a link, shows its address with the token in the fragment and reloads the list', async () => {
    expect(await createLink()).toBe(true);

    expect(store.createdUrl()).toBe(`${location.origin}/share#tok-123`);
    expect(store.links()).toEqual([LINK]);
    expect(store.saving()).toBe(false);
  });

  it('revoking the new link also forgets its address', async () => {
    await createLink();

    const revoked = store.revoke('l1');
    http.expectOne({ method: 'DELETE', url: `${BASE}/l1` }).flush(null);
    await tick();
    http.expectOne({ method: 'GET', url: BASE }).flush([{ ...LINK, active: false }]);

    expect(await revoked).toBe(true);
    expect(store.createdUrl()).toBeNull();
    expect(store.links()[0].active).toBe(false);
  });

  it('explains why sharing was refused and keeps no address', async () => {
    const created = store.create({ expiresInMinutes: 60, maxViews: 1 });
    http
      .expectOne({ method: 'POST', url: BASE })
      .flush({ code: 'FORBIDDEN' }, { status: 403, statusText: 'Forbidden' });

    expect(await created).toBe(false);
    expect(store.error()).toBe('Only people who can manage this vault can share its secrets.');
    expect(store.createdUrl()).toBeNull();
    expect(store.saving()).toBe(false);
  });

  it('forgets the address when the user wants another link', async () => {
    await createLink();

    store.forgetCreated();

    expect(store.createdUrl()).toBeNull();
    expect(store.links()).toEqual([LINK]);
  });
});
