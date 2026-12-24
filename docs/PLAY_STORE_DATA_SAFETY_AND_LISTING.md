# BITTU AI — Play Console Data Safety & Store Listing (working draft)

Last reviewed: 25 December 2026

> Do not submit this worksheet unchanged. It is based on the repository source, not a live audit of every deployed service, SDK, provider configuration, or Play Console account. Verify the production environment and final AAB first.

## Store listing draft

**App name:** Bittu AI

**Short description (under 80 characters):**  
Hindi-English AI assistant for chat, voice, search and useful phone actions.

**Full description:**

BITTU AI is a Hindi and English personal assistant for everyday questions and supported phone tasks.

**Ask and learn**
- Chat in Hindi, Hinglish or English.
- Ask questions using the AI model configured for the service.
- Search the web when available and review returned source links.

**Voice assistant**
- Use Android speech recognition to turn speech into text.
- Hear responses with Android text-to-speech.
- Optional on-device wake-word mode, subject to device support and permissions.

**Useful phone tools**
- Open supported apps and Android settings.
- Use supported timers and routines.
- Check basic battery and network status.
- Optional screen-reading accessibility feature, enabled by the user in Android settings.

**Photo and PDF tools**
- Choose a photo for analysis by the configured vision service.
- Open Bhasha-X for PDF text extraction and translation. Bhasha-X is a separate web service and may use third-party OCR/translation providers.

**Your account and data**
- Sign in for account-linked cloud chat and memory.
- Request account deletion in the app or on the BITTU AI account-deletion website.
- Review the Privacy Policy before using online AI, search, photo analysis or document translation.

Some features require internet access, a supported Android service, device permissions, or an available model/search provider. Provider availability and response time can vary. BITTU AI does not guarantee every phone command works on every device.

**Category suggestion:** Productivity (confirm the best category in Play Console).  
**Ads:** No ad placement was identified in the reviewed source files; verify the final dependency tree and remote content before selecting “No ads.”  
**Support contact:** A dedicated privacy/support email has not been supplied. Add a monitored support email before submitting the listing.

## Preliminary Data Safety worksheet

Google Play's exact form wording can change. Answer for the shipped app, all included SDKs, and all enabled server-side providers.

| Data type | Source evidence | Preliminary treatment |
|---|---|---|
| Email address | Supabase Auth sign-up/sign-in uses email. | Collected; account management. |
| User IDs | Supabase Auth UUID scopes cloud rows. | Collected; account management/app functionality. |
| Messages and user-generated content | Chat text and AI answers are stored in Supabase history/request records; prompts/context may go to the active model provider. | Collected; app functionality. Review sharing with model providers. |
| Photos | Selected JPEG can be sent through the API to the configured vision provider; code says it is not inserted into BITTU chat-memory tables. | Collected/processed for functionality if uploaded off-device; declare provider processing/sharing as the current form requires. |
| Audio | Android SpeechRecognizer converts speech to text; the OS recognition provider may process microphone audio. Wake-word detection is documented as on-device. | Verify on the release device/provider. Do not claim audio is never transmitted. |
| App activity / diagnostics | Backend records request timing, provider and success/failure category; source says timing logs omit message and answer text. | Review whether the current form classifies this as app interactions or diagnostics; confirm production logging. |
| Session/request identifiers | App-generated session/request IDs are stored with account-linked records. | Assess against Play's “Device or other IDs” definition; these are not advertising IDs. |
| Location | Manifest declares coarse/fine location. Source documentation says Maps uses last-known location locally and does not send it to BITTU chat API. | Verify all code paths and SDKs. If no location leaves the device/is collected by an SDK, it may not meet Play's collected definition. |
| Other sensitive categories | No evidence in the reviewed manifest and primary API paths that BITTU collects contacts, financial, health or private message data. | Do not select unless another shipped feature/SDK actually collects it. |

### Security, sharing and deletion

- **Encryption in transit:** API/web use HTTPS and Android manifest disables cleartext traffic. Confirm every production endpoint/provider route uses HTTPS.
- **Account deletion:** App and web portal expose authenticated deletion. The Supabase Edge Function validates the access token and deletes the Auth user. The migration declares ON DELETE CASCADE for bittu_messages, bittu_session_memories and bittu_chat_requests. This is source-code evidence, not a completed live deletion test.
- **Sharing:** Chat context and optional photos are sent to the active AI provider; search queries may go to SearXNG/upstream engines; Android speech recognition may use the OS speech provider. Verify active providers and their terms.
- **Retention:** Account-linked chat, memory and request rows remain until user deletion or other configured removal. Provider logs/backups may have separate retention. Do not invent a fixed backup deletion period.
- **Data not sold / ads:** Select only after the owner confirms there is no data sale or advertising use and verifies the final app dependencies.

## Live Supabase verification — 25 December 2026

The connected BITTU-AI-Memory project was inspected read-only:

- Project ref: pwxnrkaqgqpktyflmvxq; status ACTIVE_HEALTHY.
- Edge Function delete-bittu-account is ACTIVE, version 2, and verify_jwt is true.
- The three expected tables exist and RLS is enabled: bittu_messages, bittu_session_memories, bittu_chat_requests.
- Database foreign-key metadata confirms ON DELETE CASCADE from all three tables to auth.users.
- Current aggregate table row counts at the latest read-only check are 90 messages, 0 memory rows, and 49 request rows. These are project-wide counts, not assigned to or identifying any one user.
- Supabase security check reports Leaked Password Protection Disabled. Supabase documentation says this feature requires Pro or above, so it cannot be enabled on the current Free plan. No paid upgrade was made.

**Not verified:** No disposable account was created or deleted in this check. No claim is made that live account deletion passed. Function secrets were not inspected or exposed. The website URLs could not be independently loaded by the available public-page checker, so deployment availability remains unconfirmed.

## Owner verification required before submission

1. Inspect the final AAB merged manifest and dependency/SBOM report; list every SDK and its data practices.
2. Confirm the active Edge Function has its required server-side secret configuration. Never put the service-role key in Android, website JavaScript or this repository.
3. Confirm the production site serves:
   - Privacy Policy: https://bittu-ai-web.onrender.com/privacy.html
   - Account deletion: https://bittu-ai-web.onrender.com/delete-account.html
4. Confirm active model, vision, SearXNG/upstream search, speech-recognition, analytics and crash-reporting providers. Update this worksheet and the public policy if they differ.
5. Verify local memory, logs, crash reports and backups after deletion; state only retention periods actually configured.
6. Leaked Password Protection requires Supabase Pro or above and is unavailable on the current Free plan. No paid upgrade was made. Keep strong password rules and review the feature if the owner later chooses a paid plan.
7. Decide target audience accurately in Play Console. Do not select children or a mixed-age audience unless the product is actually designed/marketed to that audience; follow Families policy if applicable.
8. Confirm ads, app category, support contact, content rating, app access instructions and developer details.
9. If sign-in is required, provide reviewer access using a dedicated review account, never the owner's personal account or production credentials.

## Dedicated test-account deletion procedure

Use a new disposable account containing no personal or production information. Never share its password or access token.

1. Create and verify the throwaway account on the deployed BITTU web portal or Android app.
2. Add one harmless test chat message and one saved memory note. Keep the test account alias locally.
3. Sign out and sign back in; verify it sees only its own test data.
4. Use Delete account in the web portal and confirm the permanent-deletion prompt.
5. Verify the portal returns to signed-out state and the deleted account can no longer sign in.
6. In Supabase Dashboard, verify the Auth user is absent and zero rows remain in bittu_messages, bittu_session_memories and bittu_chat_requests for that user.
7. Repeat using a second disposable account through Android in-app deletion if both clients are release-supported.
8. Record date, build version, test alias, expected/actual result and redacted screenshots.

**Pass criteria:** Auth user deleted; all three tables contain zero rows for that user; deleted account cannot sign in; UI confirms only after server success; an unrelated account's data remains intact.

**Current status:** Not verified against a separate live test account. Do not mark complete until the deployed steps pass.

## Listing assets still required

- 512 × 512 px high-resolution app icon.
- 1024 × 500 px feature graphic.
- At least 2 real screenshots from the release app (recommended 4–6; do not show mock features).
- Optional preview video.
- Accurate support contact and developer details.
- Privacy Policy and external account-deletion URLs entered in Play Console.
- Complete Data Safety, App content, content rating, target audience, ads and app access declarations.
