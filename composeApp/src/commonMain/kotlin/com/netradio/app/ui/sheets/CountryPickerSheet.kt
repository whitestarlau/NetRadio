package com.netradio.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netradio.app.data.Country
import com.netradio.app.i18n.LocalStrings
import com.netradio.app.ui.flagEmoji

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryPickerSheet(
    countries: List<Country>,
    selected: Country?,
    onDismiss: () -> Unit,
    onSelect: (Country?) -> Unit,
) {
    val strings = LocalStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }

    val source = remember(countries) {
        if (countries.isEmpty()) fallbackCountries() else countries
    }
    val filtered = remember(source, query, strings.language) {
        val keyword = query.trim()
        if (keyword.isEmpty()) {
            source
        } else {
            source.filter { country ->
                strings.countryName(country.code, country.name).contains(keyword, ignoreCase = true) ||
                    country.name.contains(keyword, ignoreCase = true) ||
                    country.code.contains(keyword, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Text(
                text = strings.countryPickerTitle,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = strings.countryPickerSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(14.dp))

            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                placeholder = {
                    Text(
                        text = strings.countrySearchPlaceholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                ),
            )

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(modifier = Modifier.fillMaxHeight()) {
                item(key = "global") {
                    CountryRow(
                        flag = "🌐",
                        title = strings.worldwide,
                        subtitle = strings.allCountries,
                        count = 0,
                        selected = selected == null || selected.code.isBlank(),
                        onClick = { onSelect(null) },
                    )
                }
                items(filtered, key = { it.code }) { country ->
                    CountryRow(
                        flag = flagEmoji(country.code),
                        title = strings.countryName(country.code, country.name),
                        subtitle = country.name,
                        count = country.stationcount,
                        selected = selected?.code?.equals(country.code, ignoreCase = true) == true,
                        onClick = { onSelect(country) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CountryRow(
    flag: String,
    title: String,
    subtitle: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val strings = LocalStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(34.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = flag, fontSize = 20.sp)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle.isNotBlank() && !subtitle.equals(title, ignoreCase = true)) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (count > 0) {
            Text(
                text = strings.stationCount(count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = strings.selected,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Spacer(modifier = Modifier.size(20.dp))
        }
    }
}

/** Used when the directory call fails: the picker still works offline. */
fun fallbackCountries(): List<Country> = listOf(
    Country(name = "China", code = "CN"),
    Country(name = "United States of America", code = "US"),
    Country(name = "United Kingdom", code = "GB"),
    Country(name = "Japan", code = "JP"),
    Country(name = "South Korea", code = "KR"),
    Country(name = "France", code = "FR"),
    Country(name = "Germany", code = "DE"),
    Country(name = "Italy", code = "IT"),
    Country(name = "Spain", code = "ES"),
    Country(name = "Canada", code = "CA"),
    Country(name = "Australia", code = "AU"),
    Country(name = "Brazil", code = "BR"),
    Country(name = "India", code = "IN"),
    Country(name = "Russia", code = "RU"),
    Country(name = "Netherlands", code = "NL"),
    Country(name = "Sweden", code = "SE"),
)
