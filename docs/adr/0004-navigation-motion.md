# ADR 0004: Navigation 3, one activity, and Material 3 Expressive motion

- Status: accepted
- Date: 2026-12-08

## Context

The M5 UI used a hand-written `AppNavState` with a sealed `Screen` and a `when (screen)` in one
Compose content. It kept one back stack and had no transitions. The product now wants the native
Google navigation and motion model:

- a single activity, with the back stack and transitions owned by one navigation layer;
- Navigation 3 (`NavDisplay`) instead of a private state machine;
- Material 3 Expressive motion (`MotionScheme.expressive()`) as the global motion scheme;
- predictive back with gesture progress, cancel and commit;
- no third-party navigation or animation library.

## Decision

1. **Navigation 3 1.2.2** (latest stable, 2026-12-02) owns the back stack through
   `rememberNavBackStack`. Keys are a `@Serializable sealed interface Route : NavKey`.
2. The live `ConnectedHost` is **not** a key: it carries a socket and Rust handles and cannot be
   restored. `PinnaceNavigator` keeps it in snapshot state for as long as the Remote entry is
   composed, and drops it in `onDispose`, after the pop transition. A restored Remote key with no
   host falls back to the device list.
3. `PinnaceTheme` retains `MotionScheme.expressive()` as the global motion scheme for components.
   Navigation motion does not read `MaterialTheme.motionScheme`: the official navigation presets
   below carry Google's own Material 3 specs, and this app declares no duration, easing, spring
   stiffness, damping ratio, slide distance or scale locally.
4. `PinnaceNavigationTransitions` only selects a preset by visual depth; it defines no animation:
   - moving to a deeper level uses
     `HorizontalSharedAxisNavigationTransitions.forwardTransform()`;
   - moving back uses `HorizontalSharedAxisNavigationTransitions.backwardTransform()`;
   - destinations on the same level use `FadeThroughNavigationTransitions.transform()`;
   - `predictivePopTransitionSpec` is not overridden. Material 3's gesture phase returns a
     `MutableContentTransform`, which NavDisplay 1.2.2 cannot consume, so NavDisplay keeps its own
     official default predictive-back transform for gesture progress, cancel and commit
     (b/561731740);
   - `NavDisplay` runs inside `SharedTransitionLayout`, so shared transitions between scenes are
     available to entry content through `LocalNavAnimatedContentScope`.
5. `rememberSaveableStateHolderNavEntryDecorator` and
   `rememberViewModelStoreNavEntryDecorator` give each destination its own saved UI state and
   ViewModel store. `dropUnlessResumed` guards toolbar navigation, and `PinnaceNavigator` rejects
   duplicate pushes from rapid taps.

### Dependency choice

The navigation presets ship in **material3 1.6.0-alpha02**. Using an alpha artifact is accepted
for navigation motion: the alternative is hand-copying Google's presets or hand-composing slide,
fade and scale effects, which is exactly what this decision rejects. The Compose BOM
(2026.12.00) stays in place for the rest of the stack; only material3 is overridden in the version
catalog. Material 3's own POM requires Compose `1.14.0-alpha02`, so Gradle resolves those
foundation/ui/animation/runtime artifacts to that compatible version while every other Compose
artifact keeps its BOM version. Navigation 3 stays on the stable 1.2.2.

## Consequences

- Dependencies: Compose BOM 2026.12.00, material3 1.6.0-alpha02 (explicit override),
  navigation3 1.2.2, lifecycle 2.11.1. Compose foundation/ui/animation/runtime resolve to the
  `1.14.0-alpha02` that material3 requires.
- No navigation animation code, constants or easing curves exist in this repository. The
  navigation layer chooses a Google preset from entry depth metadata and nothing else.
- Adding a destination means adding a `Route` subtype, an entry with its depth metadata, and a
  `PinnaceNavigator` action. It never means writing animation code in the screen.
- The Remote screen keeps its own `BackHandler` for local layers (IME, sheets, window → launcher);
  when it finally leaves, the back stack pop animates through the official backward transform.
- Revisit the explicit material3 override when a stable material3 release exposes the same
  navigation presets; removing the override restores the BOM's material3 version without touching
  screens or routes.
