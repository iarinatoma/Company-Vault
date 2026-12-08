import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideTestBackend } from '@app-testing/test-backend';
import { SharedSecret } from '@app/share/models/share-link';
import { SharedSecretStore } from './shared-secret-store';

const REDEEM = '/api/v1/share-links/redeem';

const SHARED: SharedSecret = {
  name: 'Wi-Fi Office',
  type: 'LOGIN',
  value: 'office-wifi',
  fields: { username: 'guest', url: null, customFields: [] },
  expiresAt: '2026-12-08T10:00:00Z',
  remainingViews: 0,
};

describe('SharedSecretStore', () => {
  let store: SharedSecretStore;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [SharedSecretStore, ...provideTestBackend()] });
    store = TestBed.inject(SharedSecretStore);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('uses no view until the person opens the link, then shows the secret exactly once', async () => {
    store.init('tok-123');
    expect(store.state()).toBe('ready');
    http.expectNone(REDEEM);

    const opening = store.open();
    const post = http.expectOne({ method: 'POST', url: REDEEM });
    expect(post.request.body).toEqual({ token: 'tok-123' });
    post.flush(SHARED);
    await opening;

    expect(store.state()).toBe('opened');
    expect(store.secret()).toEqual(SHARED);
    expect(store.revealed()).toEqual({ value: 'office-wifi', fields: SHARED.fields });

    await store.open();
    http.expectNone(REDEEM);
  });

  it('tells that an expired, used-up or revoked link no longer works', async () => {
    store.init('tok-123');

    const opening = store.open();
    http
      .expectOne(REDEEM)
      .flush({ code: 'SHARE_LINK_INVALID' }, { status: 404, statusText: 'Not Found' });
    await opening;

    expect(store.state()).toBe('invalid');
    expect(store.secret()).toBeNull();
  });

  it('lets the person try again after too many attempts', async () => {
    store.init('tok-123');

    const first = store.open();
    http
      .expectOne(REDEEM)
      .flush({ code: 'RATE_LIMIT_EXCEEDED' }, { status: 429, statusText: 'Too Many Requests' });
    await first;

    expect(store.state()).toBe('error');
    expect(store.error()).toBe('Too many attempts. Please wait a minute and try again.');

    const second = store.open();
    http.expectOne(REDEEM).flush(SHARED);
    await second;

    expect(store.state()).toBe('opened');
    expect(store.error()).toBeNull();
  });

  it('has nothing to open when the link has no token', async () => {
    store.init(null);

    await store.open();

    expect(store.state()).toBe('missing');
    http.expectNone(REDEEM);
  });
});
