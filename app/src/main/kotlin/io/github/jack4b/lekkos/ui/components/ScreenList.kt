package io.github.jack4b.lekkos.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.R

/** Na tablecie i składanym telefonie wiersze nie rozciągają się przez cały ekran. */
private val MaxContentWidth = 640.dp

/** Wspólny układ ekranów: lista na całą wysokość i ewentualna akcja przy dolnej krawędzi, pod kciukiem. */
@Composable
fun ScreenList(
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    bottomAction: (@Composable () -> Unit)? = null,
    fadeUnderAction: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val bottom = padding.calculateBottomPadding()
    Box(
        modifier.fillMaxSize().padding(
            start = padding.calculateStartPadding(direction),
            end = padding.calculateEndPadding(direction),
        ),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            state = state,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 16.dp,
                bottom = bottom + if (bottomAction != null) 104.dp else 24.dp,
            ),
            modifier = Modifier.widthIn(max = MaxContentWidth).fillMaxSize(),
            content = content,
        )
        if (bottomAction != null) {
            // Treść gaśnie pod przyciskiem, zamiast wystawać spod jego krawędzi.
            if (fadeUnderAction) {
                val background = MaterialTheme.colorScheme.background
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom + 112.dp)
                        .background(Brush.verticalGradient(0f to background.copy(alpha = 0f), 0.45f to background)),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = MaxContentWidth).fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = bottom + 16.dp),
            ) { bottomAction() }
        }
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.headlineLarge, modifier = modifier.semantics { heading() })
}

/** Ekran otwierany z zakładki, z przyciskiem wstecz. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(title: String, onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                    }
                },
            )
        },
        content = content,
    )
}
