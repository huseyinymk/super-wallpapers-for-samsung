# Security Policy

## Reporting a Vulnerability

If you discover a security vulnerability in **Super Wallpapers for Samsung** (for example, a way around the signature check, a signing key flaw, or a way to make the app install something else), please **do not open a public issue**.

Instead, report it privately with [GitHub's form for vulnerabilities](https://github.com/huseyinymk/super-wallpapers-for-samsung/security/advisories/new), or by e-mail to huseyin@yamakoglu.com.

Please include:
- App version, phone, Android and One UI version.
- Clear steps to reproduce or a minimal proof of concept.
- Potential impact (what data, permission, or boundary is affected).

Verified security fixes are published in an upcoming release, and you are credited in the GitHub security advisory if you wish.

## Supported Versions

Only the latest release receives security fixes.

## Checking a Download

Every release is signed with the same key. `apksigner verify --print-certs <file>.apk` has to show this SHA-256 digest of the certificate:

```text
72e9a3cffc231269d94153f8040bf5545e8273a9581befde8f33081c79d18587
```

GitHub builds every release from the public source code and signs a record of it. The [GitHub CLI](https://cli.github.com) checks a file against that record:

```text
gh attestation verify <file>.apk --repo huseyinymk/super-wallpapers-for-samsung
```

## Scope

- **In scope:** the app (`io.github.huseyinymk.superwallpapers`), the converter, and the helper classes added to wallpapers.
- **Out of scope:** The wallpaper code of Xiaomi and Meizu and Samsung's software (report those to their makers).
