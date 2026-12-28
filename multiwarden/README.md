# Multiwarden for Android: maintainer notes

Multiwarden for Android is a fork of [bitwarden/android](https://github.com/bitwarden/android)
that makes the Password Manager app work with **several unlocked Bitwarden accounts at the same
time**. It is the Android counterpart of the Multiwarden browser extension
and desktop app ([multiwarden/clients](https://github.com/multiwarden/clients)) and follows the same rules. This
file records exactly where Multiwarden differs from upstream, so that upstream syncs stay easy.

## How multiple accounts work on Android

Bitwarden's app already keeps several vaults unlocked: switching accounts does not lock the
account you leave until its own vault timeout passes (and never, with the timeout "Never"). It
only ever _reads_ the active account's vault, though. Multiwarden reads the other unlocked vaults
too: their encrypted data comes from the local database and is decrypted with that account's own
SDK client, which Bitwarden keeps initialised while the account is unlocked. Nothing is sent to a
server and no keys are copied between accounts.

Other accounts' vaults are as fresh as their last sync (Bitwarden syncs the active account).

## Design rule: hooks, not rewrites

All new logic lives in Multiwarden-only files. Upstream files get small, commented hooks that
call into them. Every hook is marked with a `Multiwarden:` comment, so
`git grep -n "Multiwarden:"` lists them all.

CI checks that no hook goes missing (for example in a sync that merged badly):
`multiwarden/hooks.json` records how many `Multiwarden:` markers and references to Multiwarden
code each upstream file has, and `multiwarden/scripts/check-hooks.mjs` fails when a file has
fewer. After adding, moving or removing a hook on purpose, run
`node multiwarden/scripts/check-hooks.mjs --update` and commit `hooks.json`.

### Multiwarden-only files

| File                                                                            | What it does                                                                                                                                                                                                         |
| ------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiAccountVault*`        | Lists the unlocked accounts other than the active one, decrypts their ciphers, finds which account owns an item and generates its TOTP code.                                                                         |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenAutofill.kt`    | Loads autofill items from every unlocked account (active account first) and adds the account's email to each item's subtitle.                                                                                        |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenCombinedVault*` | The combined vault: every unlocked account's items and folders together, each labelled with its account ("account · folder", item subtitles end with the account).                                                   |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenActiveAccount*`, `MultiwardenAccountSession.kt` | Opening, changing and creating items in the account they belong to. That account is the active one while a screen for the item is open, without a visible switch; the user's own account returns when the screen closes. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenCredentials.kt` | Passkeys and passwords of the other unlocked accounts for Android's Credential Manager. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/ui/`                       | The "Combined" row in the account switcher, the combined vault's avatars on the account button, the "Save to account" picker, and Settings → Multiwarden (`ui/settings/`).                                                                                                                         |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenSettings.kt`    | Multiwarden's own settings, the same for every account (Remember which account to save to, Suggest the last used account first, the names and autofill choice of each account, the order of the items, Hide Premium notices).                                                                                                                                       |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenSaveAccounts.kt` | Remembers which account was last used to save or fill in a login, per website or app, stored as hashes. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenAccountOptions.kt`, `MultiwardenAutofillAccounts.kt` | The user's own name for each account, and which accounts autofill suggests and in what order. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenTransfer.kt`, `MultiwardenCipherContent.kt`, `ui/transfer/` | "Copy or move to account": stores a copy in the other account, reads it back, compares it, and only then puts the original in the trash. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenItemOrder.kt`, `MultiwardenLastUsed.kt`, `ui/MultiwardenSortActionItem.kt` | Sorting the vault's items by name, last edited, created or last used. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenPremiumStateManager.kt` | Hide Premium notices: wraps Bitwarden's `PremiumStateManager` so the upgrade cards and Plan row are not offered.                                                                                                     |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenArchive.kt` | Hide Premium notices: "Archive" is not offered for items of accounts without Premium. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenServerCipher.kt` | Reads an item as the server has it now, before a move or merge puts anything in the trash. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenAccountChoice.kt`, `ui/MultiwardenAccountChoicePicker.kt` | "Delete account" and "Export vault" in the combined vault: which account they are about. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenIconServers.kt` | Each website icon in the combined vault comes from the server of the item's own account. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenItemIds.kt` | Which item a master password prompt is about, so that the password of the item's own account is checked. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenHealthReport.kt`, `MultiwardenVaultTidy.kt`, `MultiwardenTidyVault.kt`, `ui/health/` | Settings → Health: the password check and the duplicate logins of every unlocked account, and what a merge may move to the trash. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenBlockedUris.kt` | Block autofill entries match subdomains on either scheme and accept `*` wildcards. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenAuthCallbacks.kt` | Duo, WebAuthn and SSO sign-ins return through `bitwarden://` for every server: Bitwarden's cloud app links (`https://bitwarden.com/duo-callback`) only open Bitwarden's own application ID. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenEnvironment.kt` | Keeps the server picked for a new account: a sync or token refresh of the active account no longer switches it back to the active account's server mid-login. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/MultiwardenLogin.kt` | The password login uses the server the login screen shows and a trimmed email address, and a failed login names the server that answered. |
| `app/src/main/kotlin/com/x8bit/bitwarden/multiwarden/di/`                       | Hilt module that provides `MultiAccountVault`, `MultiwardenCombinedVault`, `MultiwardenActiveAccount` and `MultiwardenSettings`.                                                                                                                 |
| `app/src/test/kotlin/com/x8bit/bitwarden/multiwarden/`                          | Tests for the above, and for the autofill provider with a second unlocked account.                                                                                                                                   |
| `multiwarden/multiwarden.gradle`                                                | Build settings: application ID `com.multiwarden.android`, version, app name and icon, F-Droid flavor only, release signing.                                                                                          |
| `multiwarden/android/`                                                          | Resources that replace Bitwarden's: app name per build type, launcher icon and colour, splash icon, the logos on the sign-in screens and in autofill, and indigo copies of Bitwarden's blue illustrations and icons. |
| `multiwarden/scripts/recolor-drawables.mjs`                                     | Writes those indigo copies; run it after an upstream sync.                                                                                                                                                           |
| `app/src/main/res/drawable/ic_multiwarden*.xml` | The icons of Settings → Multiwarden, Health and the sort button, the same drawings as the extension, desktop app and iOS. |
| `multiwarden/`                                                                  | Version, sync bookkeeping, hook list and scripts.                                                                                                                                                                    |
| `.github/workflows/multiwarden-*.yml`                                           | The Multiwarden build/test/release and the nightly upstream sync.                                                                                                                                                    |
| `.github/README.md`                                                             | The repository front page (GitHub shows it instead of upstream's README).                                                                                                                                            |
| `fastlane/metadata/android/en-US/`                                              | App title, descriptions and icon that IzzyOnDroid and other F-Droid repositories read.                                                                                                                               |

### Upstream files with hooks

| File                                                                                                                                                                                         | Hook                                                                                                                                        |
| -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| `ui/src/main/kotlin/com/bitwarden/ui/platform/theme/color/ColorScheme.kt`                                                                                                                    | Multiwarden palette: zinc greys and the Multiwarden indigo in place of Bitwarden's primitive colours (light and dark).                      |
| `app/build.gradle.kts`                                                                                                                                                                       | Applies `multiwarden/multiwarden.gradle` at the end.                                                                                        |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/autofill/provider/AutofillCipherProviderImpl.kt`                                                                                               | Cards, logins and identities from every unlocked account, labelled; "locked" only when no account is unlocked; each account's own policies. |
| `app/src/main/kotlin/com/x8bit/bitwarden/AutofillCallbackViewModel.kt`                                                                                                                       | Picking a suggestion decrypts the item from the account that owns it.                                                                       |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/autofill/manager/AutofillTotpManagerImpl.kt`                                                                                                   | TOTP auto-copy uses the owning account's premium status and code.                                                                           |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/autofill/manager/AutofillCompletionManagerImpl.kt`                                                                                             | Organization events are only recorded for the active account's items.                                                                       |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/autofill/di/AutofillModule.kt`                                                                                                                 | Passes `MultiAccountVault` to the classes above.                                                                                            |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/vault/feature/vault/VaultViewModel.kt`, `VaultScreen.kt`                                                                                         | Reads the vault through `MultiwardenCombinedVault`; "Combined" turns the combined vault on, picking an account turns it off. While it is on, the account button shows the unlocked accounts' avatars. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/vault/feature/itemlisting/VaultItemListingViewModel.kt`, `VaultItemListingScreen.kt`, `app/src/main/kotlin/com/x8bit/bitwarden/ui/platform/feature/search/SearchViewModel.kt` | Folder, type and search lists read the combined vault. The autofill item picker offers "Combined" in its account switcher and fills another account's item from that account. TOTP selection stays single-account. |
| `VaultViewModel.kt`, `VaultItemListingViewModel.kt`, `SearchViewModel.kt` (above), `ui/tools/feature/send/SendViewModel.kt` | Premium in the combined vault: archiving an item needs Premium on the item's own account; opening the archive and starting a file Send need it on any unlocked account. |
| `ui/vault/feature/util/CipherListViewExtensions.kt`, `ui/vault/feature/vault/VaultContent.kt`, `vault/util/VaultDataExtensions.kt`, and the vault, item list, item and edit view models | Hide Premium notices: no "Archive" in the menus of items whose account has no Premium, and no archive in the vault while it only leads to an upgrade. Archived items stay reachable. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/vault/feature/verificationcode/VerificationCodeViewModel.kt` | The verification codes of every unlocked account, for the items whose own account may use them. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/platform/feature/settings/accountsecurity/deleteaccount/`, `deleteaccountconfirmation/` | In the combined vault, "Delete account" asks which account, works in it until the screens close, and says which one it is. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/vault/feature/item/VaultItemViewModel.kt`, `ui/vault/feature/addedit/VaultAddEditViewModel.kt` | Work in the account that owns the item while the screen is open. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/vault/feature/addedit/VaultAddEditViewModel.kt`, `VaultAddEditScreen.kt`, `VaultAddEditItemContent.kt`, `handlers/VaultAddEditCommonHandlers.kt` | "Save to account" for new items, in the combined vault and when autofill saves a login. |
| `app/src/main/kotlin/com/x8bit/bitwarden/MainViewModel.kt`, `ui/platform/feature/rootnav/RootNavViewModel.kt`, `data/vault/manager/VaultLockManagerImpl.kt`, `di/VaultManagerModule.kt` | Opening another account's item is not an account switch: the UI does not start over and the user's own account does not time out. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/auth/feature/vaultunlock/VaultUnlockViewModel.kt`, `data/vault/manager/VaultLockManagerImpl.kt` | The lock screen always unlocks the account it shows, and an unlock starts over when the account's keys are still loaded. In the combined vault, "Lock" and "Lock now" lock every account. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/vault/repository/VaultRepositoryImpl.kt`, `di/VaultRepositoryModule.kt`                                                                        | Reading an item and its TOTP code falls back to the other unlocked account that owns it; changing it, archiving, and deleting or changing a Send, happens in that account.                                                                      |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/auth/repository/AuthRepository*.kt`, and the vault, list, search and verification code view models above | The master password prompt checks the password of the account that owns the item. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/vault/manager/VaultSyncManagerImpl.kt` | A sync that opening another account's item cut off starts again when its account is back, and only counts once its data is stored. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/autofill/processor/AutofillProcessorImpl.kt` | Offers to save a login when any unlocked account may save it. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/platform/feature/settings/exportvault/*` | "Export vault" asks which account in the combined vault. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/platform/feature/settings/folders/addedit/*` | A new folder asks which account it goes into in the combined vault; one inside another folder goes into that folder's account. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/credentials/manager/BitwardenCredentialManager*.kt`, `processor/CredentialProviderProcessorImpl.kt`, `di/CredentialProviderModule.kt`, `CredentialProviderViewModel.kt`, `data/vault/datasource/sdk/model/Fido2CredentialStoreImpl.kt` | Offer the passkeys and passwords of every unlocked account, also while the active one is locked. The list screen that signs in works in the owning account. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/auth/repository/model/UserState.kt`, `data/auth/manager/UserStateManagerImpl.kt`, `di/AuthManagerModule.kt`, `ui/vault/feature/vault/util/UserStateExtensions.kt`, `ui/src/main/kotlin/com/bitwarden/ui/platform/components/account/` | The user's own name for an account: in the account switcher, the avatars and wherever an account is named. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/vault/feature/item/VaultItemScreen.kt`, `VaultItemNavigation.kt`, `VaultItemViewModel.kt` | "Copy or move to account" in the item's menu. The screen keeps showing the item while the other account is active. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/vault/feature/vault/VaultScreen.kt` (with `VaultViewModel.kt` and the item list's) | The sort button in the app bar. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/platform/manager/di/PlatformManagerModule.kt`, `data/autofill/manager/AutofillCompletionManagerImpl.kt` | Remember when items are used, for the "Recently used" order. |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/tools/feature/send/SendViewModel.kt`, `viewsend/ViewSendViewModel.kt`, `addedit/AddEditSend*.kt` | The Send screen shows the combined vault's Sends, links use the server of the Send's own account, and a new Send asks which account it goes into. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/platform/util/EnvironmentExtensions.kt` (and the tests that expect its callbacks) | Duo, WebAuthn and SSO use `MultiwardenAuthCallbacks`' `bitwarden://` callbacks on every server, so cloud accounts can finish two-step login. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/platform/repository/EnvironmentRepositoryImpl.kt` | Follows the active account's server only when it changes (`multiwardenOnlyServerChanges`). |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/auth/feature/login/LoginViewModel.kt` (and `LoginViewModelTest`) | Calls `MultiwardenLogin` before logging in and for the error message. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/platform/datasource/network/util/HeaderUtils.kt` | `User-Agent` and `Bitwarden-Client-Version` carry the Bitwarden version (`bitwarden` in `multiwarden/version.json`), not Multiwarden's four-part version: Bitwarden's cloud answered prelogin with default KDF settings, so bitwarden.com logins failed. |
| `ui/src/main/kotlin/com/bitwarden/ui/platform/components/account/BitwardenAccountSwitcher.kt`                                                                                                | An optional extra row above the accounts. Only the chosen row (an account, or Combined) has a coloured background and a check mark; each account says under its name whether it is locked. No limit on the number of accounts (upstream: five).                                                                                                   |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/platform/feature/settings/SettingsViewModel.kt`, `SettingsScreen.kt`, `SettingsNavigation.kt`, `SettingsGraph.kt`                                                  | **Health** and **Multiwarden** rows below About (after login) that open Settings → Health and Settings → Multiwarden (their routes are in the sealed `SettingsGraph`). |
| `app/src/main/kotlin/com/x8bit/bitwarden/ui/platform/feature/vaultunlockednavbar/VaultUnlockedNavBarNavigation.kt` | Opens an item from Settings → Health. |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/billing/di/BillingModule.kt`                                                                                                                   | Wraps the `PremiumStateManager` in `MultiwardenPremiumStateManager` (Hide Premium notices).                                                 |
| `app/src/main/kotlin/com/x8bit/bitwarden/data/autofill/parser/AutofillParserImpl.kt`, `.../blockautofill/util/StringExtensions.kt` | Blocked URIs go through `isBlockedAutofillUri`, and the Block autofill dialog accepts `*`. |
| `app/src/test/.../AutofillCipherProviderTest.kt`, `AutofillCallbackViewModelTest.kt`, `AutofillTotpManagerTest.kt`, `AutofillCompletionManagerTest.kt`                                       | A `MultiAccountVault` with no other unlocked accounts, so upstream's tests keep testing upstream's behaviour.                               |

Branding is **not** done in upstream files: `multiwarden/multiwarden.gradle` adds
`multiwarden/android/res*` as each variant's highest-priority resources.

### Upstream files Multiwarden leaves out

`multiwarden/upstream-removed-paths` lists Bitwarden files that Multiwarden does not carry or
replaces with its own: Bitwarden's developer tooling, repository automation (all of its GitHub Actions workflows, code owners, labels,
review and response bots) and its issue and pull request templates. The upstream sync excludes
them, so removed files stay removed and Multiwarden's own templates are kept. The matching
entries in `.gitignore` are removed too.

## Translations

Strings Android shares with the browser extension and desktop app (Combined, the Settings →
Multiwarden page) use the extension's English text, and their translations come from
multiwarden/clients `multiwarden/locales/`. After changing them there, run
`node multiwarden/scripts/import-translations.mjs <path to multiwarden/clients>` and commit the
`values-*/strings_multiwarden_shared.xml` files. Android-only strings are translated in
`values-<locale>/strings_multiwarden.xml`. A key written as `bitwarden:key` is one of the
extension's own strings; its translations come from Bitwarden's locale files in the same checkout.

## Builds and versions

- **Application ID** `com.multiwarden.android` (`.dev` for debug builds), so Multiwarden installs next
  to the official app. Sign in again in Multiwarden; it does not share data with Bitwarden.
- **F-Droid flavor only.** The standard flavor's Firebase setup is tied to Bitwarden's application
  ID, and Multiwarden does not use Google services.
- **Version** = Bitwarden version + Multiwarden release number, from `multiwarden/version.json`
  (`2026.11.1` release `1` is `2026.11.1.1`, version code `2026110101`).
- Build locally: `./gradlew :app:assembleFdroidDebug` (needs a GitHub token with
  `read:packages` in `user.properties` as `gitHubToken=...`, for Bitwarden's SDK).

### Releases

Run **Multiwarden CI** on `main` from the Actions tab with "release" ticked. It builds signed
APKs (`multiwarden-<version>.apk` for every device, and `multiwarden-<version>-<cpu>.apk` for
arm64-v8a, armeabi-v7a and x86_64) and publishes them as release `v<version>`. Bump `release`
in `multiwarden/version.json` first when Bitwarden's version has not changed.

Signing uses these repository secrets (**Settings → Secrets and variables → Actions**). Keep the
keystore safe: Android only installs updates signed with the same key.

| Secret                          | Value                             |
| ------------------------------- | --------------------------------- |
| `MULTIWARDEN_KEYSTORE_BASE64`   | The keystore file, base64-encoded |
| `MULTIWARDEN_KEYSTORE_PASSWORD` | The keystore password             |
| `MULTIWARDEN_KEY_ALIAS`         | The key's alias                   |
| `MULTIWARDEN_KEY_PASSWORD`      | The key's password                |

Create one with:

```bash
keytool -genkeypair -v -keystore multiwarden.keystore -alias multiwarden \
  -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 multiwarden.keystore   # value for MULTIWARDEN_KEYSTORE_BASE64
```

## Feature parity

Every Multiwarden feature has a spec page in
[multiwarden/multiwarden](https://github.com/multiwarden/multiwarden/tree/main/spec), shared with
the other apps, and a feature issue there with one sub-issue per platform. The
[Multiwarden parity](https://github.com/orgs/Multiwarden/projects/1) board tracks them.

- New work for a feature: open an issue with the **Platform work for a feature** form and add it
  as a sub-issue of the feature issue.
- Pull requests for a feature keep the `Feature: <id>` line from the PR template. The release
  job turns those lines into a "Multiwarden features" section in the release notes, with links
  to the spec pages.
- When a release ships a feature, update its row in
  [spec/parity.md](https://github.com/multiwarden/multiwarden/blob/main/spec/parity.md).

## Staying in sync with upstream

Multiwarden follows Bitwarden's **released** Password Manager app (tags `v<version>-bwpm`), not
their `main` branch.

- `multiwarden/upstream-commit` holds the last upstream commit Multiwarden includes, and
  `multiwarden/version.json` its version.
- `.github/workflows/multiwarden-upstream-sync.yml` runs nightly (or on demand from the Actions
  tab, optionally with a specific version). When Bitwarden has released a newer version, it
  merges upstream's changes from that commit to the release tag with
  `multiwarden/scripts/upstream-merge.sh` (a 3-way `git merge-tree`, so a single file that does
  not apply can never drop the whole update), resets `release` to 1, and opens a PR on
  `sync/bitwarden-<version>`. If opening the PR fails, the run fails with the reason and the
  next run merges again and retries; a sync is only skipped while its PR is open.
    - Clean: CI builds and tests the branch. When everything passes, the **Merge sync** job merges
      the PR and starts a release. Nothing to do.
    - `[conflicts]` PR: conflict markers are committed on the branch. Fix them with the hook table
      above as a guide, push, and merge. Then start a release by hand.
    - CI fails on a clean PR (a test, the build or the hook check): fix it on the branch, then run
      Multiwarden CI on that branch from the Actions tab to merge it.
- Manual sync, if you prefer:

    ```bash
    git remote add upstream https://github.com/bitwarden/android.git   # once
    git fetch upstream main tag v2026.12.0-bwpm
    multiwarden/scripts/upstream-merge.sh "$(cat multiwarden/upstream-commit)" v2026.12.0-bwpm
    # resolve the files it lists, then:
    git rev-parse "v2026.12.0-bwpm^{commit}" > multiwarden/upstream-commit
    ```

### Repository settings the automation needs

- **Settings → Actions → General → Workflow permissions**: tick "Allow GitHub Actions to create
  and approve pull requests" (the sync opens PRs, Merge sync merges them).
- **Settings → Branches**: a rule for `main` that requires the Multiwarden CI checks
  (`Lint`, `Build APK` and the three `Test ...` checks) before merging.
- **Settings → Secrets and variables → Actions**: the signing secrets above.

## Status

| Area                                                     | Status                                                                                              |
| -------------------------------------------------------- | --------------------------------------------------------------------------------------------------- |
| Autofill (autofill service, inline)                      | Done: every unlocked account, labelled.                                                             |
| Passkeys and passwords (Credential Manager, Android 14+) | Done: every unlocked account, labelled; signing in happens in the owning account.                      |
| Save prompt                                              | Done: "Save to account", which starts at the account last used for the website or app.              |
| Sends                                                    | Done: "Combined" shows and changes every unlocked account's Sends; new ones ask for the account.     |
| Vault screen                                             | Done: "Combined" shows every unlocked vault, labelled, and changes items in their own account. Also in the autofill item picker. |
| Sorting                                                   | Done: a sort button in the vault's app bar. No folder chips: the vault screen already lists the folders. Autofill straight from the keyboard doesn't count as "used": the app isn't told. |
| Account names                                            | Done: Settings → Multiwarden → Accounts. Kept on the device. |
| Autofill per account                                     | Done: an account can be left out, and the account last used for a website or app comes first. Android itself orders the passkeys and passwords of Credential Manager, and cards and identities are not tied to a website. |
| Copy or move between accounts                            | Done: in an item's menu, with passkeys, attachments and password history. |
| Health                                                   | Done: exposed, weak and reused passwords and duplicate logins of every unlocked account, with merge and merge all. |
