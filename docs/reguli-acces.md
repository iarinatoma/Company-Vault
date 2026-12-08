# Reguli de acces — Company Vault

Documentul descrie cine vede și cine poate modifica ce în Company Vault: vaulturi, foldere și secrete.
Regulile sunt implementate în backend, în `AccessControl`. Frontend-ul doar ascunde butoanele pe care
nu le poți folosi, iar backend-ul verifică din nou fiecare cerere.

---

## 1. Niveluri de acces

| Nivel       | Ce poți face                                                                    |
|-------------|----------------------------------------------------------------------------------|
| `NO_ACCESS` | nimic: resursa nu apare deloc                                                     |
| `READ`      | vezi resursa, afișezi (*Show*) și copiezi (*Copy*) valoarea                       |
| `WRITE`     | tot ce permite READ + creezi, editezi și muți secrete; creezi și redenumești foldere |
| `MANAGE`    | tot ce permite WRITE + ștergi; gestionezi cine are acces; muți secrete în alt vault |

Fiecare nivel le include pe cele de sub el: `NO_ACCESS < READ < WRITE < MANAGE`.

## 2. Unde se dau drepturi

- **Pe un vault**: din pagina vault-ului, secțiunile *Members* (utilizatori) și *Groups* (grupuri).
- **Pe un folder**: selectezi folderul, apoi butonul *Access*.
- **Pe un secret**: verificarea de acces ține cont și de drepturile date direct pe un secret, dar
  momentan nu există interfață pentru a le seta.

Un drept se dă fie unui **utilizator**, fie unui **grup**. Toți membrii unui grup primesc dreptul grupului.

---

## 3. Cele 6 reguli

### Regula 1 — Moștenire: vault → folder → secret

Ce ai pe un vault ai automat pe toate folderele și secretele din el. Ce ai pe un folder ai automat
pe toate secretele din acel folder.

> Ana are `WRITE` pe vault-ul *IT Infrastructure*. Fără alte setări, are `WRITE` pe fiecare folder și
> pe fiecare secret din el.

### Regula 2 — Override: nivelul cel mai specific câștigă

Când se calculează nivelul tău pe un secret, se urcă pe rând: **secret → folder → vault**. Primul nivel
pe care există o regulă pentru tine (directă sau prin grup) decide, iar nivelurile de mai sus nu mai contează.

Override-ul merge **în ambele sensuri**:
- **în jos**: `WRITE` pe vault, dar `READ` pe folderul *Produktion* înseamnă că în *Produktion* poți doar citi;
- **până la zero**: `READ` pe vault, dar `NO_ACCESS` pe folderul *HR* înseamnă că folderul *HR* și
  secretele din el nu apar deloc;
- **în sus**: `READ` pe vault, dar `WRITE` pe folderul *Dev* înseamnă că în *Dev* poți edita.

`NO_ACCESS` se salvează ca regulă explicită doar pe foldere și pe secrete, unde blochează moștenirea.
Pe un vault, `NO_ACCESS` înseamnă pur și simplu că dreptul se șterge (vezi regula 6).

### Regula 3 — Grupuri, pe fiecare nivel

Grupurile pot primi drepturi pe vaulturi și pe foldere, exact ca utilizatorii. Pe **același nivel**,
se ia **maximul** dintre dreptul tău direct și drepturile grupurilor din care faci parte.

> Pe folderul *Dev*, Ion are direct `READ`, iar grupul *Backend Team* (din care face parte) are
> `WRITE`. Pe *Dev*, Ion are `WRITE`.

Maximul se ia doar pe nivelul care decide. O regulă mai specifică bate una mai generală, chiar dacă
cea generală vine de la un grup și e mai mare:

> Grupul lui Ion are `MANAGE` pe vault, dar Ion are direct `READ` pe folderul *Produktion*. Pe
> *Produktion*, Ion are `READ`.

### Regula 4 — Roluri și tipuri de vault

- **Auditor**: nu are niciodată acces la secrete și nu poate primi acces. Încercarea dă eroare
  (`VALIDATION_FAILED`). Auditorul vede doar jurnalele de audit.
- **Administrator**: **nu** are acces automat la secrete. Vede toate vaulturile generale și de proiect
  în listă, dar fără secrete dacă nu i s-a dat acces. Poate în schimb **recupera accesul**: poate
  gestiona membrii unui vault sau ai unui folder chiar dacă nu are `MANAGE`, iar acțiunea se
  înregistrează ca avertisment în log.
- **Vault personal**: e privat. Proprietarul are `MANAGE`, nu poate fi partajat cu nimeni (nici
  folderele din el), iar administratorul nu are acces și nu poate recupera accesul la el.
- **Vault arhivat**: secretele se pot citi, dar nu se mai pot modifica și nu se mai pot da drepturi noi
  (`VAULT_ARCHIVED`).

### Regula 5 — Cine gestionează accesul

| Ce                          | Cine poate                                                                |
|-----------------------------|----------------------------------------------------------------------------|
| membrii și grupurile vault-ului | cine are `MANAGE` pe vault; administratorul (recuperare)                |
| accesul la un folder        | cine are `MANAGE` pe folder (direct sau moștenit din vault); administratorul |

Ultimul membru cu `MANAGE` al unui vault nu poate fi scos și nu i se poate coborî nivelul
(`LAST_MANAGER`), altfel vault-ul ar rămâne fără manager.

### Regula 6 — Scos din vault = scos din tot ce e înăuntru

Când un utilizator sau un grup e **scos dintr-un vault** sau primește `NO_ACCESS` pe vault, se șterg
automat și toate drepturile lui pe folderele și secretele din acel vault. Altfel ar putea rămâne
„uitat” cu acces pe un folder.

Tot așa, drepturile se șterg împreună cu resursa:
- folder șters → drepturile pe folder dispar;
- secret șters → drepturile pe secret dispar;
- vault șters → toate drepturile pe vault, foldere și secrete dispar;
- grup șters → toate drepturile grupului dispar.

---

## 4. Intrarea într-un vault (`canEnter`)

Poți **deschide** un vault dacă:
- ai cel puțin `READ` pe vault, **sau**
- ai cel puțin `READ` dat **explicit** pe un folder sau pe un secret din el (direct sau prin grup).

Al doilea caz e pentru colaboratori externi: cineva care nu are acces la vault, dar căruia i s-a dat
acces doar la un folder. Vault-ul apare în lista lui cu nivelul `NO_ACCESS`, îl poate deschide și
vede **doar** folderele și secretele la care are acces. Pagina afișează mesajul *„Sie sehen nur die
Ordner und Secrets, die mit Ihnen geteilt wurden.”*

În răspunsul `VaultResponse`, câmpul `canEnter` spune frontend-ului dacă să afișeze panoul de secrete.

---

## 5. Cine are acces la un secret

Butonul *Access* de la fiecare secret (vizibil pentru cine are `MANAGE` pe secret) arată lista tuturor
celor care pot vedea secretul. Pentru fiecare apar:
- **nivelul efectiv**, calculat exact ca în regulile 1–3;
- **sursa**: direct pe secret, din folder („vom Ordner …”) sau din vault („vom Tresor”);
- **grupul**, dacă nivelul vine de la un grup („über Gruppe …”).

Cine are `NO_ACCESS` (de exemplu printr-un override pe folder) nu apare, iar auditorii nu apar
niciodată. Lista e doar de citit: accesul se schimbă din membrii vault-ului sau din *Access* la folder.
Administratorul poate vedea lista la orice secret, în afara vaulturilor personale.

---

## 6. Exemple pe scurt

| Situație                                                            | Rezultat                                        |
|----------------------------------------------------------------------|--------------------------------------------------|
| `READ` pe vault, nimic altceva                                      | citește tot vault-ul                              |
| `WRITE` pe vault, `READ` pe folderul A                              | în A doar citește, în rest editează               |
| `READ` pe vault, `NO_ACCESS` pe folderul B                          | nu vede folderul B și nici secretele din el       |
| nimic pe vault, `READ` pe folderul A                                | vede vault-ul, dar doar folderul A                |
| nimic pe vault, `WRITE` pe folderul A                               | în A creează, editează și mută secrete            |
| grupul are `WRITE` pe vault, el are direct `READ` pe vault          | `WRITE` (același nivel, se ia maximul)            |
| grupul are `MANAGE` pe vault, el are direct `READ` pe folderul A    | în A: `READ` (folderul e mai specific)            |
| scos din vault, dar avea `WRITE` pe folderul A                      | pierde și accesul la A                            |
| auditor                                                             | niciodată acces la secrete                        |
| administrator fără drepturi                                         | vede vault-ul în listă, nu vede secretele         |

---

## 7. Ce se vede în interfață

Butoanele urmează nivelul pe **fiecare** element, nu doar pe vault:

| Buton                         | Condiție                                                              |
|-------------------------------|------------------------------------------------------------------------|
| *Show*, *Copy*                | `READ` pe secret                                                       |
| *Edit*, *Move*                | `WRITE` pe secret                                                      |
| *Delete* (secret)             | `MANAGE` pe secret                                                     |
| *Access* (secret)             | `MANAGE` pe secret — lista „cine are acces”                            |
| mutare în alt vault           | `MANAGE` pe secret                                                     |
| *Share* (link unic)           | `MANAGE` pe vault                                                      |
| *New secret*                  | `WRITE` pe folderul selectat; fără folder selectat, `WRITE` pe vault   |
| *+ Folder*                    | `WRITE` pe vault                                                       |
| *Rename folder*               | `WRITE` pe folder                                                      |
| *Access*, *Delete folder*     | `MANAGE` pe folder                                                     |

Într-un vault arhivat nu apare niciun buton de modificare.

---

## 8. Detalii tehnice

### Cum se calculează nivelul (`AccessControl.levelOf`)

```
dacă utilizatorul e AUDITOR            → NO_ACCESS
resursa = secretul / folderul / vault-ul cerut
repetă:
    reguli = dreptul direct al utilizatorului + drepturile grupurilor lui, pe resursa curentă
    dacă există cel puțin o regulă     → întoarce maximul lor
    resursa = părintele (secret → folderul lui sau vault-ul; folder → vault-ul)
dacă nu mai există părinte             → NO_ACCESS
```

### Ordinea verificărilor la un secret

1. poți intra în vault? Dacă nu → `403`
2. există secretul în vault? Dacă nu → `404`
3. ai nivelul cerut pe secret? Dacă nu → `403`

Astfel, cine nu are acces la vault nu poate afla dacă un anumit secret există.

### Unde e în cod

| Ce                                    | Fișier                                                             |
|---------------------------------------|---------------------------------------------------------------------|
| calculul nivelului, `canEnter`, revocări | `backend/.../access/service/AccessControl.java`                  |
| drepturile grupurilor (tabel)         | `access/model/GroupAccessGrant.java`, migrarea `2026-12-07-16-00-create-group-access-grants.xml` |
| ștergerea drepturilor unui grup șters | `access/service/AccessGrantCleanup.java`                            |
| membrii vault-ului                    | `vault/service/VaultMemberService.java`, `vault/api/VaultMemberController.java` |
| accesul pe folder                     | `folder/service/FolderMemberService.java`, `folder/api/FolderMemberController.java` |
| secrete / foldere după nivel          | `secret/service/SecretService.java`, `folder/service/FolderService.java` |
| „cine are acces la un secret”         | `AccessControl.whoCanReach`, `secret/service/SecretAccessService.java`, `secret/api/SecretAccessController.java` |
| interfață                             | `frontend/.../secrets/ui/secrets-panel/`, `frontend/.../secrets/ui/secret-access-dialog/`, `frontend/.../vaults/ui/folder-access-dialog/` |

### Endpoint-uri

```
/api/v1/vaults/{vaultId}/members                       GET, POST
/api/v1/vaults/{vaultId}/members/{userId}              PUT, DELETE
/api/v1/vaults/{vaultId}/members/groups                GET
/api/v1/vaults/{vaultId}/members/group-options         GET
/api/v1/vaults/{vaultId}/members/groups/{groupId}      PUT, DELETE

/api/v1/vaults/{vaultId}/folders/{folderId}/members    (aceleași rute ca la vault)

/api/v1/vaults/{vaultId}/secrets/{secretId}/access     GET  (cine are acces la secret)
```

### Teste

- `AccessControlTest`: moștenire, override, grupuri, revocare la scoaterea din vault.
- `AccessControlWhoCanReachTest`: lista „cine are acces” (sursa, grupul, override-ul la `NO_ACCESS`).
- `VaultMemberControllerIT`, cap-coadă prin API:
  - folder cu `NO_ACCESS` ascunde folderul și secretele;
  - override `READ` pe folder blochează editarea doar acolo;
  - acces doar pe un folder: vezi doar acel folder;
  - scos din vault: pierzi și accesul pe foldere;
  - „cine are acces la un secret”: nivel și sursă per persoană; un cititor nu are voie să vadă lista, adminul are.
- `SecretServiceTest`, `FolderServiceTest`, `VaultServiceTest`: verificările pe fiecare operație.