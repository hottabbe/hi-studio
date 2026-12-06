package com.hyperos.islandstudio

import java.util.Locale

internal enum class PackagePickerMark { Checked, Indeterminate, Unchecked }

internal data class PackagePickerSelection(
    val allApps: Boolean = true,
    val included: Set<String> = emptySet(),
    val excluded: Set<String> = emptySet(),
    val channels: Map<String, PackageChannelSelection> = emptyMap()
) {
    fun includes(packageName: String): Boolean =
        packageName !in excluded && (allApps || packageName in included)

    fun masterMark(installed: Set<String>): PackagePickerMark = when {
        allApps && excluded.isEmpty() && channels.values.none { !it.allChannels } ->
            PackagePickerMark.Checked
        !allApps && included.isEmpty() -> PackagePickerMark.Unchecked
        !allApps && installed.isNotEmpty() && installed.all(::includes) &&
            channels.values.none { !it.allChannels } -> PackagePickerMark.Checked
        else -> PackagePickerMark.Indeterminate
    }

    fun toggleMaster(installed: Set<String>): PackagePickerSelection =
        PackagePickerSelection(allApps = masterMark(installed) != PackagePickerMark.Checked)

    fun toggleApp(packageName: String, installed: Set<String>): PackagePickerSelection {
        val next = withApp(packageName, !includes(packageName))
        return if (next.allApps && installed.isNotEmpty() && installed.none(next::includes)) {
            PackagePickerSelection(allApps = false)
        } else {
            next
        }
    }

    fun withApp(packageName: String, selected: Boolean): PackagePickerSelection = copy(
        included = when {
            allApps -> included
            selected -> included + packageName
            else -> included - packageName
        },
        excluded = when {
            selected -> excluded - packageName
            allApps -> excluded + packageName
            else -> excluded
        },
        channels = channels - packageName
    )

    fun withChannels(selection: PackageChannelSelection): PackagePickerSelection =
        withApp(selection.packageName, true).copy(
            channels = if (selection.allChannels) channels - selection.packageName
            else channels + (selection.packageName to selection)
        )

    fun applyTo(trigger: TriggerConditionConfig): TriggerConditionConfig = trigger.copy(
        packageFilter = included.joinToString(","),
        excludedPackages = excluded.joinToString(","),
        matchNoPackages = !allApps && included.isEmpty(),
        packageChannelSelections = channels.values.toList()
    )

    companion object {
        fun from(trigger: TriggerConditionConfig): PackagePickerSelection {
            val allowed = parse(trigger.packageFilter)
            val excluded = parse(trigger.excludedPackages)
            val allApps = !trigger.matchNoPackages && trigger.packageFilter.isBlank()
            val included = if (trigger.matchNoPackages) emptySet() else allowed - excluded
            val channels = trigger.packageChannelSelections
                .map { it.copy(packageName = it.packageName.lowercase(Locale.ROOT)) }
                .filter { it.packageName !in excluded && (allApps || it.packageName in included) }
                .distinctBy { it.packageName }
                .associateBy { it.packageName }
            return PackagePickerSelection(allApps, included, excluded, channels)
        }

        private fun parse(value: String): Set<String> = value.split(',')
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter(String::isNotEmpty)
            .toSet()
    }
}
