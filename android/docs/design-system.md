# AGAP Android design-system rules

## Brand identity

- `AgapBrand` is the shared brand lockup for app headers and account screens.
  Use the cropped official `agap_logo_name` wordmark. The older square
  `logo_name_nobg` image includes large transparent margins and must not be used
  as an app-bar logo. The splash uses the same cropped asset.
- Terracotta is the action color. Use `MaterialTheme.colorScheme.primary` and
  `onPrimary` together for buttons, selection, and navigation. Do not introduce
  a separate accent for each screen or use gradients and colored outer glows.
- `primary` is a fill. In the dark theme it is too dark to read as text. Use
  `AgapStatus.action` for terracotta text, icons, and links, `AgapButtonColors`
  for text and outlined buttons, and `agapFieldColors()` for labeled fields.
- Teal communicates relay/information, amber communicates waiting/warnings,
  and green communicates readiness/completion. Use `AgapStatus.info`,
  `.warning`, and `.success` for status text; these follow AGAP's selected
  theme. Fixed colors such as `GreenOnline` and `AmberWarning` are only for
  fills with white text. Emergency category colors remain defined by
  `EmergencyType`; for text in such a color, use `textColorForAccent()`.
- Light surfaces use deep evergreen text on a mineral canvas with white cards.
  Dark surfaces use a matching evergreen-charcoal palette with stronger secondary
  text contrast. All Material container,
  inverse, and outline colors are explicitly defined in `AGAPTheme`.
- Standard content cards use `AgapShape.lg`, `outlineVariant` borders, and
  `surface` backgrounds. Use the larger shapes for dialogs and sheets.
- Use sentence case for navigation, headings, badges, and actions. Use shared
  typography; secondary labels should be at least 11 sp. Do not compress profile
  information into tiny dashboard labels. Contact actions wrap and readiness
  metrics use two columns so larger text has room.
- SOS remains a protected drag-and-release interaction. Its category colors
  convey emergency type; its foreground adapts to the selected color's
  luminance. The bottom-bar SOS destination only opens the emergency screen.

## Emergency types

Incident type labels, colors, and icons must come from `ui.theme.EmergencyType`.
Do not add per-screen `when` mappings or inline incident-type colors. Agency
directory types are a separate taxonomy and may use their own mapping.

An administrator can add types that are not in `EmergencyType`. Show the types
that a person can choose, and the type of their own report, through
`EmergencyTypeOption`. Its `label` is the short label of a standard type or the
real name of an added one, so nobody takes one type for another. An added type
gets its icon and color from its agency through `EmergencyType.forAgency`, which
uses the same mapping as the hosted API.

Every type that is switched on must be reachable for an SOS. The SOS dial on Home
and the SOS type picker have six places, clockwise from the top. With seven or
more types, the first five keep their places and the sixth is More, which opens
a list of all types. `SosDial` decides what each place holds for both, so people
learn one layout. Do not shorten the list of types anywhere else.

## Layout and surfaces

- Use `AgapSpacing` for layout gaps and padding.
- Use `AgapShape` for corners.
- Use `Modifier.glassCard()` for the standard elevated-card treatment instead
  of recreating its background, border, and clipping behavior.

## Icons

Use `Icons.Outlined` by default. Filled icons are reserved for a deliberate
active or selected state, such as the active bottom-navigation item.

## Review checklist

For every new or substantially changed screen, confirm that it reuses:

1. `EmergencyType` for incident presentation;
2. `AgapSpacing`, `AgapShape`, and `glassCard()` for common layout/surfaces;
3. outlined icons unless the element is actively selected.

## Automated guard

`./gradlew :app:verifyDesignSystem` runs as part of `:app:check`. It rejects
direct ARGB literals in screen source and raw spacing/shape values that have
an `AgapSpacing` or `AgapShape` equivalent. The small legacy baseline lives in
`app/build.gradle.kts`; keep it empty whenever possible and document any
exception before adding one.

## Native UI conventions

- Use the mineral canvas and white cards in light mode; use the matching dark
  surfaces through `MaterialTheme.colorScheme`. Container, outline, and error
  colors belong to the theme, not individual screens.
- Typography uses Android's built-in sans-serif family so first launch and
  offline use do not depend on a font download. Prefer the shared text styles.
- Check pages at text size 1.5. Text in a fixed-size place, such as a badge or
  navigation label, uses `LimitTextSize` so it is not cut off. Never limit the
  lines of a message that one tap sends.
- Every map shows the OpenStreetMap credit, because its license requires it. Use
  `creditAlignment` to put it where nothing on the page covers it.
- Everything around an SOS must fit a 360 x 640 dp phone. The countdown and the type
  picker also fit a phone held sideways, because they can open over any page.
  Their buttons take their full size first and the rest shares what is left.
  `SmallScreenUiTest` checks this. Pages with the SOS dial stay upright on phones
  (`KeepUprightOnPhones`), because the dial does not fit sideways.
- A switch or check box belongs to its whole row: put `toggleable` on the row and
  `onCheckedChange = null` on the switch. A screen reader then says what it is for.
- Show codes from the server with `readableCode`, so "EN_ROUTE" reads "En route".
- A step that nobody can undo, or that reaches everyone, asks first with
  `ConfirmationDialog`. Examples are closing an incident, ending a task, sending or
  stopping a broadcast, and deleting an SOS that still waits to be passed on. The
  question says what happens and to whom, and its button names the step instead of
  saying "OK". The shared questions are in `ClosingQuestions.kt`. Sending an SOS never
  asks: the drag and the countdown protect it.
- Give buttons `heightIn(min = ...)` instead of a fixed height, so that large text is
  not cut off.
- Keep home status labels readable, put the emergency selector first, and use
  sentence case for navigation and primary actions.
- Connection settings use a dismissible Material bottom sheet. Detailed relay
  information stays inside that sheet.
- Account forms are scrollable, keyboard-aware, and capped at 440 dp. Home
  content is capped at 600 dp for larger displays.
- The bottom SOS button only navigates. Tapping an emergency category only
  selects it. Dispatch still requires dragging the center control beyond the
  dispatch threshold and releasing.
- More on Home never sends. A tap on it, or a drag past the ring and a release,
  opens the list of all types. Picking a type there only puts it on the dial in
  the place of More. The line below the dial then says to drag the red button to
  that type, and its All types button opens the list again.
- In the SOS type picker, choosing a type starts the 5-second countdown, from the
  directions and from the list alike. More shows the list in the same window, and
  Back returns to the directions. The list ignores taps for its first half
  second, so a double tap on More cannot choose a type. Opening or scrolling it
  leaves at least 15 seconds to choose.
- Home puts a wrapping readiness row directly above the emergency card. Keep
  status information compact. Relay diagnostics belong in connection settings.
  The local test variant identifies its delivery preview.
- Incident reporting puts location first and keeps Send visible. Receipts show
  the difference between dispatch receipt, a relay queue, and a local save.
- The SOS dial uses `EmergencyTypeOption.label` for visible targets and keeps
  the catalog name as its accessible icon description. A long name gets two
  lines and then an ellipsis; the drag instruction below the dial shows all of
  it. A label that is wider than its tap area grows away from the SOS button.
  High-contrast category tiles and bearing marks make the emergency selector
  feel like a navigation instrument. The filled selection and drag feedback
  communicate state without relying on color alone. Above 130% text scaling,
  icons stay in the dial and full-size wrapping category labels, More included,
  remain available below it. The picker then lists all types without More.
- The dial must not move or change its types during a drag. `rememberSosDial`
  holds back a sync until the drag ends.
- Bottom navigation sits in an inset surface with rounded corners. Preserve the
  full tab touch areas and keep its SOS action separate from dispatch.
- Sign-in uses an open brand introduction, a grouped form, and a separate guest
  action. A static location-and-relay illustration gives the introduction its
  own identity without requiring a network asset. Test-account shortcuts stay
  below the normal account actions. Guest mode explicitly labels the dial as a
  preview and never presents a real delivery confirmation.
- Readiness states use text and icons in wrapping pills. The incident report
  action uses the secondary container so it is easy to distinguish from SOS.
- Report sections have numbered headings for scanning. The receipt uses separate
  checkpoints for local persistence and dispatch confirmation; a saved or queued
  report must never appear as confirmed by dispatch. Confirmation of delivery
  must not imply responders are already on their way.
- The admin triage and responder workspaces prioritize the actionable incident
  queue over the embedded map. Provide a full-width map shortcut in the role
  header, clear connectivity labels, and shared operational metric cards that
  switch to stacked rows for narrow screens or enlarged text. Status chips and
  management filters wrap instead of disappearing beyond the right edge.
- The profile checklist describes configured preferences, not current transport
  readiness. The Bluetooth indicator reflects the relay state rather than only
  the Android radio toggle. All offline preview messaging must identify local data.
- The citizen map follows AGAP's selected theme. Its connection label reports
  online/offline state without implying that an offline relay is connected.

### UI verification

The visual direction is informed by [Android's accessibility guidance](https://developer.android.com/guide/topics/ui/accessibility/apps), the [U.S. Web Design System alert guidance](https://designsystem.digital.gov/components/alert/), and [ITU-T F.760.2 first-responder interface guidelines](https://www.itu.int/epublications/en/publication/itu-t-f-760-2-2024-04-guidelines-for-user-interface-of-first-responders-in-emergency-response-support-systems): keep critical actions prominent, use touch targets of at least 48 dp, use plain language and show the user's next action, and distinguish operational states with clear feedback.

`HomeUiTest` renders the production home components with sample data and no
network callbacks. It checks light mode, dark mode, 150% and 200% text scaling,
report navigation, connection settings, non-dispatching taps, early release,
cancelled drags, and exactly one callback after a full drag and release.
Run it with:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.travelingsalesman.agap.ui.HomeUiTest'
```

`MoreEmergencyTypesUiTest` checks that every type can be sent from the dial and
chosen in the picker when there are more than six, at normal and at 200% text,
and that More sends nothing. `SosDialTest` checks the places without a device.

The tests save screenshots in the debug app's external files directory under
`ui-review` while installed. Gradle may remove these when it uninstalls the
app after testing. These are component checks, not live emergency delivery
or physical Bluetooth validation.

The isolated offline build also includes the Compose test host. To run both
the home checks and the guest workflow checks without networking:

```powershell
.\gradlew.bat :app:connectedOfflineDebugAndroidTest '-PAGAP_TEST_BUILD_TYPE=offlineDebug' '-Pandroid.testInstrumentationRunnerArguments.class=com.travelingsalesman.agap.ui.HomeUiTest,com.travelingsalesman.agap.ui.GuestWorkflowTest'
```

`OperationalWorkspaceUiTest` checks the production admin/responder header and
metric components at 320 dp and 200% text scaling. The isolated role fixtures
use `RECEIVED` for a new incident and `ASSIGNED` for a newly dispatched unit,
matching the real API's separate incident and dispatch lifecycle states.
