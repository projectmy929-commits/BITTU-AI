# BITTU AI Ecosystem Architecture

## Product model

BITTU AI is the assistant and orchestration core. BITTU Studio is a web workspace that reuses the same Supabase identity and the existing BITTU service rather than creating a second account system or a separate runtime brain.

## Components

- **BITTU Core:** authenticated chat, voice entry points, memory, registered-provider routing, search, Android device actions and tool permissions.
- **BITTU Studio:** web surface for discovering and opening available tools and future platform modules.
- **BhashaX Document Studio:** first-party module stored in this repository at `web/bhashax/`. It handles text PDF extraction, scanned-PDF OCR, English-to-Hindi translation, per-page review and TXT/PDF exports. Android opens it on the BITTU web origin and retains its native PDF picker and safe, chunked export bridge.
- **Agent Studio:** Android local agent profiles and templates. These are prompt configurations that use BITTU's configured AI providers, not separately trained neural models.

## BhashaX privacy boundary

OCR is executed in the browser using Tesseract.js assets fetched from configured CDNs. The current translation provider is the public MyMemory endpoint and receives extracted document text. Translation quotas, service availability and quality can vary. The feature must keep an explicit disclosure before document processing; users should not upload confidential, financial, medical, identity or password documents. This integration does not claim offline translation.

## Studio delivery status

### Available in current product

- BITTU authenticated assistant.
- BhashaX PDF OCR/translation/export workspace.
- Existing Android agent, voice, study, search, writing, coding, visual and phone-tool workspaces, subject to their documented requirements.

### Planned, not yet live

- Visual multi-step automation and scheduled runs.
- Prompt-to-app / website builder and controlled deployment.
- Full image/video creator pipelines.
- Public agent/API marketplace, creator analytics and payouts.

These future modules require explicit user permissions, secure backend execution, provider/API availability, resource and cost controls, abuse prevention, audit logs and end-to-end tests. UI cards must not imply a planned feature is already operational.

## Integration rules

1. Keep one BITTU account identity and reuse backend authorization.
2. Keep model/API credentials server-side.
3. Use only adapters registered in BITTU's provider registry and enabled by verified server-side policy.
4. Preserve user approval for device, account, publishing, payment and other external side effects.
5. Keep document-processing limits and third-party transfer disclosures visible.
