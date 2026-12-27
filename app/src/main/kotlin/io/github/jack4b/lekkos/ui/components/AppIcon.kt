package io.github.jack4b.lekkos.ui.components

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.asImage
import coil3.compose.AsyncImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.data.applicationInfo

data class AppIconModel(val pkg: PackageName)

class AppIconKeyer : Keyer<AppIconModel> {
    override fun key(data: AppIconModel, options: Options): String = "app-icon:${data.pkg}"
}

/** Ładuje ikonę poza wątkiem UI, więc przewijanie długiej listy nie gubi klatek. */
class AppIconFetcher(private val model: AppIconModel, private val packages: PackageManager) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val icon = try {
            packages.applicationInfo(model.pkg.value).loadIcon(packages)
        } catch (_: PackageManager.NameNotFoundException) {
            packages.defaultActivityIcon
        }
        return ImageFetchResult(image = icon.asImage(), isSampled = false, dataSource = DataSource.DISK)
    }

    class Factory(private val packages: PackageManager) : Fetcher.Factory<AppIconModel> {
        override fun create(data: AppIconModel, options: Options, imageLoader: ImageLoader): Fetcher =
            AppIconFetcher(data, packages)
    }
}

private val grayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** Zamrożone i odinstalowane aplikacje są szare, więc stan widać bez czytania. */
@Composable
fun AppIcon(pkg: PackageName, active: Boolean, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest)
    AsyncImage(
        model = AppIconModel(pkg),
        contentDescription = null,
        placeholder = placeholder,
        error = placeholder,
        colorFilter = if (active) null else grayscale,
        alpha = if (active) 1f else 0.55f,
        modifier = modifier.size(size).clip(MaterialTheme.shapes.medium),
    )
}
