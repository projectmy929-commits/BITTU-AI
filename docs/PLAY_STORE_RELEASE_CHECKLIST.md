# BITTU AI — Google Play release checklist

This checklist is deliberately separate from a successful CI build. A green build does not prove Play Console compliance or real-device reliability.

## Build and package

- [ ] Confirm applicationId is still com.bittu.ai.
- [ ] Confirm release signing uses the exact same keystore, alias, and signing lineage as the installed version. Never create a replacement key for an update.
- [ ] Confirm the next versionCode is higher than every version previously uploaded to Play Console. The repository baseline is 137; the Play Console value is authoritative.
- [ ] Confirm compileSdk and targetSdk are 36 or higher.
- [ ] Build and inspect the signed app-release.aab; verify the expected package name and version code.
- [ ] Keep the signed release keystore and passwords in GitHub Actions secrets only.

## Required phone testing

- [ ] Install the signed build over the existing BITTU install without uninstalling; verify app data and sign-in remain intact.
- [ ] Test fresh sign-in, sign-out, password reset, expired session refresh, and account isolation.
- [ ] Test a real authenticated chat with the configured model provider. Check the provider's actual reply, not only HTTP health.
- [ ] Test Hindi and English speech recognition, text-to-speech, wake word, foreground microphone notification, and stop/mute controls.
- [ ] Test flashlight, timers/alarms, installed-app launch, Wi-Fi/Bluetooth settings, location, notifications, and Accessibility behavior on supported Android devices.
- [ ] Test Command Center quick commands, Study Sprint, Quick Break, memory save/restore, battery/network status, and connector enable/disable/open.
- [ ] Confirm plugin wording remains accurate: local connectors launch apps only; they do not read private app-account data.
- [ ] Test slow, offline, reconnecting, and sleeping-server conditions; ensure the UI never stays in a false connecting state.

## Account deletion and privacy

- [ ] Publish and verify the BITTU privacy policy at https://bittu-ai-web.onrender.com/privacy.html after the web deployment completes.
- [ ] Publish and verify the external account-deletion resource at https://bittu-ai-web.onrender.com/delete-account.html; confirm it works without the Android app.
- [ ] Verify Android and web account deletion against a dedicated test account; confirm chat, memory and request rows are removed.
- [ ] Review the Privacy Policy and confirm it matches every enabled provider, SDK, and data-retention setting before submitting.
- [ ] Complete the Google Play Data safety form accurately for account identifiers, chat content, diagnostics, microphone/speech handling, selected photos, location handling, and any other data collected by the app or SDKs.

## Google Play Console declarations and assets

- [ ] Enter the verified Privacy Policy URL and Account Deletion URL in their Play Console fields and ensure both match actual app behavior.
- [ ] Complete the Data safety form accurately for account identifiers, chat content, diagnostics, microphone/speech data, and any other data collected by the app or SDKs.
- [ ] Complete App access instructions for reviewers if sign-in is required; provide a safe review account where appropriate.
- [ ] Complete content rating, target audience, ads declaration, app category, contact email, and developer details.
- [ ] Upload app icon, feature graphic, phone screenshots, short description, and full description.
- [ ] Provide prominent in-app disclosure and Play Console declarations for sensitive permissions and special access. Justify microphone, camera, location, overlay, notifications, and Accessibility service by their actual user-facing core features. Remove any permission or service not essential.
- [ ] For AccessibilityService, document the exact user benefit, obtain explicit enabling consent, and ensure it is not used to bypass privacy controls or collect unrelated data.
- [ ] Complete any account-specific closed-testing requirement displayed by Play Console before requesting Production access.

## Release decision

- [ ] Verify all Play Console pre-launch report issues and policy warnings have been resolved or assessed.
- [ ] Publish first to an internal/closed track, test the Play-delivered artifact, then request Production review.
- [ ] Do not mark the app ready to publish until the signed AAB, declarations, assets, review access, and real-device checks above are complete.
