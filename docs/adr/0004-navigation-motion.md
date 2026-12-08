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
3. `PinnaceTheme` installs `MotionScheme.expressive()`. Every navigation spec is derived from
   `MaterialTheme.motionScheme`; no duration, easing, stiffness or damping is declared locally.
   Compose applies the system animator-scale setting to these specs, including “remove
   animations”.
4. `PinnaceNavigationTransitions` is the only place navigation motion is defined:
   - deeper/shallower destinations use the Material 3 horizontal shared axis with a 20% slide;
   - peers use fade through;
   - the slide axis is mirrored in right-to-left locales (`LocalLayoutDirection`), because
     Compose's horizontal slide offsets are absolute;
   - `predictivePopTransitionSpec` returns the same backward transform, and `NavDisplay` drives
     it from the gesture and handles cancel/commit;
   - `NavDisplay` runs inside `SharedTransitionLayout`, so shared transitions between scenes are
     available to entry content through `LocalNavAnimatedContentScope`.
5. `rememberSaveableStateHolderNavEntryDecorator` and
   `rememberViewModelStoreNavEntryDecorator` give each destination its own saved UI state and
   ViewModel store. `dropUnlessResumed` guards toolbar navigation, and `PinnaceNavigator` rejects
   duplicate pushes from rapid taps.

### Why not the Material 3 navigation-transition objects yet

`HorizontalSharedAxisNavigationTransitions` and `FadeThroughNavigationTransitions` were added in
**material3 1.6.0-alpha02** (2026-12-02). They are preview-only, and their gesture phase returns
`MutableContentTransform`, which NavDisplay 1.2.2 cannot consume. Google's own sample still carries
`TODO(b/561731740): Replace this manual navigation setup with NavDisplay once it adopts
MutableContentTransform`. Adopting them today would mean replacing NavDisplay's predictive-back
handling with hand-written `DeferredAnimatedContent`, i.e. leaving the required navigation
architecture to use a preview API. Revisit when material3 1.6 is stable **and** NavDisplay accepts
`MutableContentTransform`; at that point the transforms can replace the bodies of
`PinnaceNavigationTransitions` without touching screens or routes.

## Consequences

- The dependency set stays on stable releases: Compose BOM 2026.12.00, material3 1.5.0,
  navigation3 1.2.2, lifecycle 2.11.1.
- Adding a destination means adding a `Route` subtype, an entry with its depth metadata, and a
  `PinnaceNavigator` action. It never means writing animation code in the screen.
- The Remote screen keeps its own `BackHandler` for local layers (IME, sheets, window → launcher);
  when it finally leaves, the back stack pop animates through the same shared-axis transition.
