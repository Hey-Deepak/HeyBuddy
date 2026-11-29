# Code style

Taken from how Deepak and Lavish write Android code (DroidLibs, Timify). Follow it so the code reads like theirs.

## Layout
- Feature first: `feature/<name>/XScreen.kt`, `XViewModel.kt`, sub-composables in `feature/<name>/comp/`.
  Big view model chunks move to `feature/<name>/viewModelExt/` as extension functions.
- Beside features: `data/` (repositories, API clients), `domain/model/`, `di/` (Koin modules),
  `ui/main/` (`App.kt`, `NavHostGraph.kt`, `Screen.kt`), platform code in `platform/`.
- Feature folders are camelCase (`feature/terminalList`).
- Platform files carry a suffix: `SecureStore.android.kt`, `SecureStore.ios.kt`.

## View models (module `base`)
- Extend `BaseViewModel`. Each piece of state is its own public `mutableStateOf` field. No StateFlow, no UiState class, no MVI events.
- Actions are plain public functions, wired with method references: `onClick = viewModel::connect`.
- Async work goes in `execute { }` (loader + error dialog) or `execute(task) { }` (result into a `TaskState`).
- Errors are thrown: `failure("This phone was removed from the Mac")`. Never `try { } catch { println() }`.
- Types used by one view model are declared inside it.
- First load: `LaunchedEffect(Unit) { viewModel.start() }`.

## DI and navigation
- Koin. `single { }` for repositories/clients, `viewModel { }` for view models. One `initKoin()` per app.
- Routes: `sealed class Screen(val route: String) { data object Link : Screen("link") }` and one `NavHostGraph`.
- The NavHost gets the view model (`koinViewModel()`) and passes it into the screen.

## Compose
- Screen parameters: `navController`, `viewModel`, then platform actions as lambdas.
- Components: `modifier: Modifier = Modifier` first, then state, then callbacks, content lambda last.
- Named arguments at call sites; each Modifier call on its own line.
- `Arrangement.spacedBy(...)` over Spacers. 16 dp page padding, 12 dp gaps, 8 dp small.
- A short `// Section` comment above each UI block. No mandatory previews.

## Formatting
- No trailing commas. Explicit imports (no wildcards). Block bodies, expression bodies only for one-liners.
- Let types be inferred. Comments are rare, short, and say why.
- Constants: `const val SCREAMING_SNAKE`, private in a companion object when one class uses them.
