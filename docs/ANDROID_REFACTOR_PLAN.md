# Android Kotlin refactor — staged plan

The first extraction preserves the existing navigation and the screen behavior. It does not rename or reorder tabs.

## Completed in this change

The five actual bottom-navigation renderers are now separate Kotlin extension files:

- \`BittuDashboardHomeTab.kt\`
- \`BittuDashboardChatTab.kt\`
- \`BittuDashboardVoiceTab.kt\`
- \`BittuDashboardToolsTab.kt\`
- \`BittuDashboardMoreTab.kt\`

\`BittuDashboard.kt\` still owns the bottom-navigation state, page lifecycle, shared UI helpers and nested workspace navigation. Shared members required by the extracted screen renderers are \`internal\` within the Android module; no public library API is introduced.

The existing Android service boundaries remain separate: \`VoiceAssistantService\`, wake-word service, screen-reader accessibility service and \`PhoneCommandRouter\`.

## Remaining staged work

\`MainActivity.kt\` is still the application entry/orchestration layer and contains authentication, Android permission entry points, activity-result handling, document selection, and networking callbacks. Those concerns should be moved one at a time into focused controllers/repositories (Auth, Chat, Attachments, YouTube, and Assistant invocation) while keeping \`MainActivity\` as the navigation/permission coordinator. Do not move Android permission prompts into background services.

The nested Studio and TIYAN/Agent workspace pages remain in \`BittuDashboard.kt\` for now. They can be extracted into dedicated screen renderers after the bottom-tab refactor passes CI and Samsung smoke tests.

## Refactor acceptance criteria

- No bottom-tab labels, order, routes, or navigation behavior change.
- Shared callbacks retain the same owner and thread/lifecycle behavior.
- Android unit tests and debug APK build pass on the pull request.
- Samsung smoke tests confirm tab switching, chat submission, attachment picker, voice controls, and More navigation.
