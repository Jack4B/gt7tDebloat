package io.github.jack4b.lekkos.ui.debloat

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.analysis.PackageFilter
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.ui.components.AppSymbol
import io.github.jack4b.lekkos.ui.components.EmptyState
import io.github.jack4b.lekkos.ui.components.PackageCard
import io.github.jack4b.lekkos.ui.components.ScreenList
import io.github.jack4b.lekkos.ui.components.ScreenTitle
import io.github.jack4b.lekkos.ui.components.ShimmerList

@Composable
fun DebloatScreen(
    state: DebloatState,
    canChange: Boolean,
    scanning: Boolean,
    padding: PaddingValues,
    onSearch: (String) -> Unit,
    onFilter: (PackageFilter) -> Unit,
    onToggle: (PackageName) -> Unit,
    onSelectVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onPreview: () -> Unit,
    onPackage: (PackageAudit) -> Unit,
    onScan: () -> Unit,
) {
    ScreenList(
        padding = padding,
        bottomAction = { SelectionBar(state, onSelectVisible, onClearSelection, onPreview) },
        fadeUnderAction = false,
    ) {
        item { ScreenTitle(stringResource(R.string.debloat_title)) }
        if (!state.hasReport) {
            if (scanning) {
                item { ShimmerList(rows = 6) }
            } else {
                item {
                    EmptyState(
                        icon = R.drawable.ic_search,
                        title = stringResource(R.string.debloat_need_scan),
                        body = stringResource(R.string.debloat_need_scan_body),
                        action = stringResource(R.string.audit_scan),
                        onAction = onScan,
                    )
                }
            }
            return@ScreenList
        }
        item(key = "search") { SearchField(state.query, onSearch) }
        if (state.query.isBlank()) item(key = "filters") { Filters(state, onFilter) }

        if (state.items.isEmpty()) {
            item {
                if (state.query.isBlank()) {
                    EmptyState(
                        R.drawable.ic_check_circle,
                        stringResource(R.string.debloat_filter_empty),
                        stringResource(R.string.debloat_filter_empty_body),
                    )
                } else {
                    EmptyState(
                        R.drawable.ic_search,
                        stringResource(R.string.debloat_no_results, state.query.trim()),
                        stringResource(R.string.debloat_no_results_body),
                    )
                }
            }
        }
        // Przywracać wolno zawsze, wyłączać tylko na w pełni obsługiwanym systemie.
        val selectable = canChange || state.filter == PackageFilter.INACTIVE
        items(state.items, key = { it.name.value }) { item ->
            PackageCard(
                item = item,
                canChange = canChange,
                onClick = { if (state.selecting && item.protection == null) onToggle(item.name) else onPackage(item) },
                selected = (item.name in state.selected).takeIf { selectable },
                onToggle = { onToggle(item.name) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun SearchField(query: String, onSearch: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onSearch,
        placeholder = { Text(stringResource(R.string.debloat_search)) },
        leadingIcon = { AppSymbol(R.drawable.ic_search) },
        trailingIcon = if (query.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = { onSearch("") }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear))
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Search,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@StringRes
private fun label(filter: PackageFilter): Int = when (filter) {
    PackageFilter.RECOMMENDED -> R.string.filter_recommended
    PackageFilter.BACKGROUND -> R.string.filter_background
    PackageFilter.ADS -> R.string.filter_ads
    PackageFilter.TELEMETRY -> R.string.filter_telemetry
    PackageFilter.AI -> R.string.filter_ai
    PackageFilter.INACTIVE -> R.string.filter_inactive
    PackageFilter.PROTECTED -> R.string.filter_protected
    PackageFilter.ALL -> R.string.filter_all
}

@Composable
private fun Filters(state: DebloatState, onFilter: (PackageFilter) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        state.filters.forEach { filter ->
            FilterChip(
                selected = filter == state.filter,
                onClick = { onFilter(filter) },
                label = { Text("${stringResource(label(filter))} ${state.counts[filter] ?: 0}") },
            )
        }
    }
}

@Composable
private fun SelectionBar(state: DebloatState, onSelectVisible: () -> Unit, onClear: () -> Unit, onPreview: () -> Unit) {
    AnimatedVisibility(
        visible = state.selecting,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            leadingContent = {
                IconButton(onClick = onClear) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear)) }
                IconButton(onClick = onSelectVisible) {
                    Icon(painterResource(R.drawable.ic_select_all), stringResource(R.string.debloat_select_all))
                }
            },
        ) {
            Text(
                pluralStringResource(R.plurals.selected_count, state.selected.size, state.selected.size),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 8.dp).align(Alignment.CenterVertically),
            )
            Button(onClick = onPreview) {
                Text(
                    stringResource(
                        if (state.filter == PackageFilter.INACTIVE) R.string.debloat_restore_selected else R.string.debloat_preview,
                    ),
                )
            }
        }
    }
}
