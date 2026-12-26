# Android APK signing

Parent (Promagh) and Child (nmaX) use the **same release keystore** so updates
retain a consistent signing identity.

## Keystore location

Place the private file locally at the repository root:

`keystore/promagh-release.jks`

The `keystore/` directory and keystore file extensions are ignored by Git.
Never commit or upload the keystore or its passwords.

If the file is stored elsewhere, set `KEYSTORE_FILE` to its absolute path.

## Gradle environment variables

Set these variables in the environment used to run Gradle:

- `KEYSTORE_PASSWORD`: keystore password
- `KEY_ALIAS`: alias of the signing key inside the keystore
- `KEY_PASSWORD`: password of that key

Optional:

- `KEYSTORE_FILE`: absolute or repository-relative path to the JKS file.
  Defaults to `keystore/promagh-release.jks`.

Both `:parent:assembleRelease` and `:child:assembleRelease` read the same
variables and keystore. Do not put passwords in source files, Gradle properties
committed to Git, or command lines that may be saved in shell history.

Keep at least one encrypted backup of the original JKS and its credentials.
Losing it can prevent signing compatible updates to already-installed releases.
