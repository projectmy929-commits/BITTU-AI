# BITTU AI Ecosystem Architecture

## Product model

BITTU AI is the shared assistant and orchestration core. BITTU Studio is a separate web workspace that reuses the same Supabase identity and the existing BITTU service rather than creating a second account system or independent model brain.

## Components

- **BITTU Core:** authenticated chat, voice entry points, memory, provider routing, search, Android device actions and tool permissions.
- **BITTU Studio:** web surface for discovering and opening available tools and future platform modules.
- **BhashaX Document Studio:** first-party module stored in this repository at `web/bhashax/`. It handles text PDF extraction, scanned-PDF OCR, English-to-Hindi translation, per-page review and TXT/PDF exports. Android opens it on the BITTU web origin and retains its native PDF picker and safe, chunked export bridge.
- **Agent Studio:** existing Android local agent profiles and templates; these are prompt configurations, not separately trained neural models.
- **HAPI-1:** a future model backend, not the current live brain. It must remain out of production routing until a persistent database is configured, a real trained checkpoint exists, versioned Hindi/English evaluations pass, and deployment health/readiness checks succeed.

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

1. Keep a single BITTU account identity and reuse backend authorization.
2. Keep model/API credentials server-side.
3. Preserve user approval for device, account, publishing, payment and external side effects.
4. Gate HAPI-1 on actual readiness and quality evaluations; do not silently route live users to an untrained checkpoint.
5. Keep document-processing limits and third-party transfer disclosures visible.
