package com.scanni.app.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.scanni.app.di.AppGraph
import com.scanni.app.ui.document.DocumentScreen
import com.scanni.app.ui.editpage.EditPageScreen
import com.scanni.app.ui.library.LibraryScreen
import com.scanni.app.ui.review.ReviewScreen
import com.scanni.app.ui.scanner.ScannerScreen
import com.scanni.app.ui.settings.SettingsScreen
import com.scanni.app.ui.theme.Motion
import kotlinx.serialization.Serializable

@Serializable
object LibraryRoute

@Serializable
object ScannerRoute

@Serializable
object ReviewRoute

@Serializable
data class DocumentRoute(val documentId: String, val share: Boolean = false)

@Serializable
data class EditPageRoute(val pageId: String)

@Serializable
object SettingsRoute

/** @param startWithCamera opens the scanner over the library when the app starts */
@Composable
fun ScanniNavHost(graph: AppGraph, startWithCamera: Boolean) {
    val nav = rememberNavController()
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!started && startWithCamera) nav.navigate(ScannerRoute)
        started = true
    }

    NavHost(
        nav,
        startDestination = LibraryRoute,
        enterTransition = { slideInHorizontally(Motion.move()) { forward * it / 8 } + fadeIn(Motion.move()) },
        exitTransition = { fadeOut(Motion.exit()) },
        popEnterTransition = { fadeIn(Motion.move()) },
        popExitTransition = { slideOutHorizontally(Motion.exit()) { forward * it / 8 } + fadeOut(Motion.exit()) },
    ) {
        composable<LibraryRoute> {
            LibraryScreen(
                graph,
                onScan = { nav.navigate(ScannerRoute) { launchSingleTop = true } },
                onReview = { nav.navigate(ReviewRoute) { launchSingleTop = true } },
                onOpenDocument = { nav.navigate(DocumentRoute(it)) { launchSingleTop = true } },
                onOpenSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
            )
        }
        composable<ScannerRoute> {
            ScannerScreen(
                graph,
                onLeave = { nav.backToLibrary() },
                onReview = { nav.navigate(ReviewRoute) { launchSingleTop = true } },
            )
        }
        composable<ReviewRoute> {
            ReviewScreen(
                graph,
                onCamera = {
                    // After importing from the library there is no camera underneath.
                    if (!nav.popBackStack(ScannerRoute, inclusive = false)) {
                        nav.navigate(ScannerRoute) { popUpTo(ReviewRoute) { inclusive = true } }
                    }
                },
                onDiscarded = { nav.backToLibrary() },
                onSaved = { id, share ->
                    nav.navigate(DocumentRoute(id, share)) { popUpTo(LibraryRoute) }
                },
            )
        }
        composable<DocumentRoute> { entry ->
            val route = entry.toRoute<DocumentRoute>()
            // Sharing was asked for once; coming back to this screen must not repeat it.
            var share by rememberSaveable { mutableStateOf(route.share) }
            DocumentScreen(
                graph, route.documentId, shareNow = share,
                onBack = { nav.backToLibrary() },
                onEditPage = { nav.navigate(EditPageRoute(it)) { launchSingleTop = true } },
            )
            LaunchedEffect(Unit) { share = false }
        }
        composable<EditPageRoute> { entry ->
            EditPageScreen(graph, entry.toRoute<EditPageRoute>().pageId, onDone = { nav.popBackStack<EditPageRoute>(inclusive = true) })
        }
        composable<SettingsRoute> {
            SettingsScreen(graph, onBack = { nav.popBackStack<SettingsRoute>(inclusive = true) })
        }
    }
}

/** Safe to call twice: a fast double tap must not pop the library itself. */
private fun NavController.backToLibrary() {
    popBackStack(LibraryRoute, inclusive = false)
}
