package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.ic_attach_file
import com.yet1other.bit.resources.ic_bluetooth
import com.yet1other.bit.resources.ic_chat
import com.yet1other.bit.resources.ic_keyboard_arrow_down
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_mic
import com.yet1other.bit.resources.ic_more_vert
import com.yet1other.bit.resources.ic_photo_camera
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.ic_reach_nearby
import com.yet1other.bit.resources.ic_send
import org.jetbrains.compose.resources.painterResource

/** Every design-system piece on one page, for review in light and dark. */
@Composable
private fun DesignSystemSample() {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionHeader("Floating top bar")
            FloatingTopBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                navigationIcon = {
                    CircleIconButton(painterResource(Res.drawable.ic_arrow_back), "Back", onClick = {})
                },
                actions = {
                    CircleIconButton(painterResource(Res.drawable.ic_more_vert), "More options", onClick = {})
                },
            ) {
                FloatingTitlePill(
                    title = "Sam",
                    onClick = {},
                    contentDescription = "Sam. Nearby. Bluetooth. End-to-end encrypted",
                    avatar = { IdentityAvatar("S", colorIndex = 5, size = AvatarSize.Small) },
                    status = {
                        FloatingTitlePillDefaults.StatusIcon(painterResource(Res.drawable.ic_reach_nearby))
                        FloatingTitlePillDefaults.StatusText("Nearby")
                        FloatingTitlePillDefaults.Separator()
                        FloatingTitlePillDefaults.StatusIcon(painterResource(Res.drawable.ic_bluetooth))
                        FloatingTitlePillDefaults.Separator()
                        FloatingTitlePillDefaults.StatusIcon(painterResource(Res.drawable.ic_lock))
                    },
                )
            }
            FloatingTopBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                navigationIcon = {
                    CircleIconButton(painterResource(Res.drawable.ic_arrow_back), "Cancel selection", onClick = {})
                },
            ) {
                FloatingTitlePill(title = "3 selected")
            }

            SectionHeader("Floating composer")
            FloatingComposerBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                actions = {
                    CircleIconButton(painterResource(Res.drawable.ic_mic), "Voice messages", onClick = {})
                },
            ) {
                FloatingComposerField(
                    value = "",
                    onValueChange = {},
                    placeholder = "Message",
                    accessibilityLabel = "Message to Sam",
                    leading = {
                        CircleIconButton(
                            painterResource(Res.drawable.ic_attach_file),
                            "Attach photo or file",
                            onClick = {},
                            style = CircleIconButtonStyle.Surface,
                            elevated = false,
                        )
                    },
                )
            }
            FloatingComposerBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                actions = {
                    CircleIconButton(
                        painterResource(Res.drawable.ic_send),
                        "Send",
                        onClick = {},
                        style = CircleIconButtonStyle.Filled,
                    )
                },
            ) {
                FloatingComposerField(
                    value = "Battery at 40%. I stay near the tent until the others are back from the lake.",
                    onValueChange = {},
                    placeholder = "Message",
                )
            }

            SectionHeader("Search bar and network chip")
            AppSearchBar(
                query = "",
                onQueryChange = {},
                placeholder = "Search chats",
                modifier = Modifier.padding(AppSearchBarDefaults.OuterPadding),
                trailing = {
                    NetworkChip(
                        icon = painterResource(Res.drawable.ic_bluetooth),
                        contentDescription = "12 in this area. Bluetooth mesh on.",
                        onClick = {},
                        text = "12",
                        iconTint = MaterialTheme.colorScheme.primary,
                    )
                },
            )

            SectionHeader("Circle buttons")
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircleIconButton(painterResource(Res.drawable.ic_keyboard_arrow_down), "Tonal", onClick = {})
                CircleIconButton(
                    painterResource(Res.drawable.ic_more_vert),
                    "Surface",
                    onClick = {},
                    style = CircleIconButtonStyle.Surface,
                )
                CircleIconButton(
                    painterResource(Res.drawable.ic_send),
                    "Filled",
                    onClick = {},
                    style = CircleIconButtonStyle.Filled,
                )
                CircleIconButton(
                    painterResource(Res.drawable.ic_send),
                    "Disabled",
                    onClick = {},
                    enabled = false,
                    style = CircleIconButtonStyle.Filled,
                )
            }

            SectionHeader("Avatars")
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IdentityAvatar("S", colorIndex = 5, size = AvatarSize.Small)
                IdentityAvatar("A", colorIndex = 0, size = AvatarSize.Medium) {
                    AvatarBadge(painterResource(Res.drawable.ic_radar))
                }
                IdentityAvatar("M", colorIndex = 3, size = AvatarSize.Medium, selected = true)
                IdentityAvatar("R", colorIndex = 6, size = AvatarSize.ExtraLarge) {
                    AvatarBadge(painterResource(Res.drawable.ic_photo_camera), size = 32.dp)
                }
                IdentityAvatar("?", colorIndex = null, size = AvatarSize.Hero)
            }

            SectionHeader("Generated avatars")
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PeerAvatar(Avatar.Shape(index = 34, color = 15), "S", size = AvatarSize.Small)
                PeerAvatar(Avatar.Shape(index = 43, color = 5), "A", size = AvatarSize.Medium) {
                    AvatarBadge(painterResource(Res.drawable.ic_radar))
                }
                PeerAvatar(Avatar.Emoji(index = 5, color = 1), "M", size = AvatarSize.Large)
                PeerAvatar(Avatar.Letter(color = 18), "R", size = AvatarSize.ExtraLarge)
                PeerAvatar(Avatar.Shape(index = 23, color = 3), "D", size = AvatarSize.Hero)
            }

            SectionHeader("Reactions and delivery status")
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReactionChipRow(
                    items =
                        listOf(
                            ReactionChipItem(
                                "1",
                                "👍",
                                1,
                                selected = false,
                                contentDescription = "React with thumbs up",
                            ),
                            ReactionChipItem(
                                "2",
                                "❤️",
                                2,
                                selected = true,
                                contentDescription = "Your reaction: red heart, 2",
                            ),
                            ReactionChipItem(
                                "3",
                                "🙏",
                                1,
                                selected = true,
                                contentDescription = "Your reaction: folded hands",
                                pending = true,
                            ),
                        ),
                    onChipClick = {},
                    onOverflowClick = {},
                )
                DeliveryStatus.entries.forEach { DeliveryStatusIcon(it) }
            }
            Row(Modifier.padding(horizontal = 16.dp)) {
                ReactionChipRow(
                    items =
                        List(7) {
                            ReactionChipItem(
                                "$it",
                                "😂",
                                1,
                                selected = false,
                                contentDescription = "Face with tears of joy",
                            )
                        },
                    onChipClick = {},
                    onOverflowClick = {},
                )
            }

            SectionHeader("Grouped list")
            Column(
                Modifier.fillMaxWidth()
                    .background(GroupedListDefaults.pageColor)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                GroupedListSection(header = "Privacy") {
                    GroupedListItem(0, 3, onClick = {}, supportingContent = { Text("Everyone nearby") }) {
                        Text("Who can find me")
                    }
                    GroupedSwitchListItem(1, 3, checked = true, onCheckedChange = {}) { Text("Read receipts") }
                    GroupedListItem(2, 3, onClick = null, supportingContent = { Text("3F2A 91C0") }) {
                        Text("Fingerprint")
                    }
                }
                CollapsibleSectionHeader("Archived", expanded = false, onToggle = {})
            }

            SectionHeader("Empty state and loading")
            EmptyState(
                title = "No chats yet",
                icon = painterResource(Res.drawable.ic_chat),
                body = "3 peers are in this area. Start a chat with the button below.",
                contentPadding = PaddingValues(horizontal = 48.dp),
                action = { EmptyStateDefaults.ActionButton("Open live area", onClick = {}) },
            )
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AppLoadingIndicator()
                AppLoadingIndicator(contained = true)
            }
        }
    }
}

@Preview
@Composable
private fun DesignSystemLightPreview() {
    AppTheme(darkTheme = false) { DesignSystemSample() }
}

@Preview
@Composable
private fun DesignSystemDarkPreview() {
    AppTheme(darkTheme = true) { DesignSystemSample() }
}

@Preview
@Composable
private fun DesignSystemReducedMotionPreview() {
    AppTheme(darkTheme = false, reduceMotion = true) { DesignSystemSample() }
}
