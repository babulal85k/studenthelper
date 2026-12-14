package com.studenthelper.app.core.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.FileSizeUnit

data class SizeQuickPreset(
    val label: String,
    val value: String,
    val unit: FileSizeUnit
)

val DefaultDocumentSizePresets = listOf(
    SizeQuickPreset("100 KB", "100", FileSizeUnit.KB),
    SizeQuickPreset("200 KB", "200", FileSizeUnit.KB),
    SizeQuickPreset("500 KB", "500", FileSizeUnit.KB),
    SizeQuickPreset("1 MB", "1", FileSizeUnit.MB),
    SizeQuickPreset("2 MB", "2", FileSizeUnit.MB)
)

/**
 * Reusable KB / MB target file size adjuster for Photo Studio, Document Scanner, and PDF Workstation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileSizeTargetRow(
    sizeInput: String,
    unit: FileSizeUnit,
    onSizeInputChanged: (String) -> Unit,
    onUnitChanged: (FileSizeUnit) -> Unit,
    label: String = "Target Max Size",
    quickPresets: List<SizeQuickPreset> = DefaultDocumentSizePresets,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = sizeInput,
                onValueChange = { next ->
                    val filtered = next.filter { it.isDigit() || it == '.' }
                    if (filtered.count { it == '.' } <= 1) {
                        onSizeInputChanged(filtered)
                    }
                },
                label = { Text("$label (${unit.label})") },
                placeholder = { Text(if (unit == FileSizeUnit.KB) "e.g. 200" else "e.g. 1.5") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1.3f)
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                FileSizeUnit.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = unit == option,
                        onClick = {
                            if (option != unit) {
                                val converted = FileSizeConverter.convertInputBetweenUnits(sizeInput, unit, option)
                                onUnitChanged(option)
                                if (converted.isNotEmpty()) {
                                    onSizeInputChanged(converted)
                                }
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = FileSizeUnit.entries.size
                        )
                    ) {
                        Text(option.label)
                    }
                }
            }
        }

        if (quickPresets.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickPresets.forEach { preset ->
                    val selected = unit == preset.unit && sizeInput.trim() == preset.value
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUnitChanged(preset.unit)
                            onSizeInputChanged(preset.value)
                        },
                        label = { Text(preset.label) }
                    )
                }
            }
        }

        val parsedBytes = FileSizeConverter.parseToBytes(sizeInput, unit)
        if (parsedBytes != null) {
            Text(
                text = "Target limit: ${FileSizeConverter.formatBytes(parsedBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
