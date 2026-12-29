use crate::app::{LibraryFilter, Message, NavTab, RightPanel, SonoraApp};
use crate::domain::models::{format_duration_ms, StatsPeriod, Track};
use crate::theme::{Palette, Strings, BODY_FONT, DISPLAY_FONT, MONO_FONT};
use iced::alignment::{Horizontal, Vertical};
use iced::widget::{
    button, column, container, image as iced_image, row, scrollable, slider, space, text,
    text_input,
};
use iced::{Background, Border, Color, Element, Length, Padding, Theme};

pub fn render_root(app: &SonoraApp) -> Element<'_, Message> {
    let p = Palette::for_theme(app.theme);
    let s = Strings::for_lang(app.lang);

    let sidebar = render_sidebar(app, p, &s);
    let main_area = render_main(app, p, &s);

    let mut body_row = row![sidebar, main_area].height(Length::Fill);
    if app.right_panel != RightPanel::None {
        body_row = body_row.push(render_right_panel(app, p, &s));
    }

    let player_bar = render_player_bar(app, p, &s);

    container(column![body_row, player_bar].height(Length::Fill))
        .width(Length::Fill)
        .height(Length::Fill)
        .style(move |_| container::Style {
            background: Some(Background::Color(p.bg)),
            text_color: Some(p.text),
            ..Default::default()
        })
        .into()
}

fn render_sidebar<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let brand = row![
        container(space().width(10).height(10)).style(move |_| container::Style {
            background: Some(Background::Color(p.accent)),
            border: Border {
                radius: 5.0.into(),
                ..Default::default()
            },
            ..Default::default()
        }),
        text("Sonora")
            .font(DISPLAY_FONT)
            .size(22)
            .color(p.text)
    ]
    .spacing(10)
    .align_y(Vertical::Center);

    let nav_items = [
        (NavTab::Home, s.home),
        (NavTab::Search, s.search),
        (NavTab::Library, s.library),
        (NavTab::Playlists, s.playlists),
        (NavTab::Stats, s.stats),
        (NavTab::Settings, s.settings),
    ];

    let mut nav_col = column![brand].spacing(8);
    for (tab, label) in nav_items {
        let active = app.tab == tab;
        let btn = button(
            text(label)
                .font(BODY_FONT)
                .size(14)
                .color(if active { p.accent_ink } else { p.muted }),
        )
        .width(Length::Fill)
        .padding([10, 14])
        .style(move |_theme: &Theme, status| button::Style {
            background: Some(Background::Color(if active {
                p.accent
            } else if matches!(status, button::Status::Hovered) {
                p.surface_alt
            } else {
                Color::TRANSPARENT
            })),
            text_color: if active { p.accent_ink } else { p.text },
            border: Border {
                radius: 10.0.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .on_press(Message::Navigate(tab));
        nav_col = nav_col.push(btn);
    }

    let footer = column![
        text("v0.0.22 · Apache-2.0")
            .font(MONO_FONT)
            .size(11)
            .color(p.muted),
    ]
    .spacing(4);

    container(
        column![nav_col, space().height(Length::Fill), footer]
            .padding(Padding {
                top: 22.0,
                right: 14.0,
                bottom: 16.0,
                left: 14.0,
            })
            .height(Length::Fill),
    )
    .width(204)
    .height(Length::Fill)
    .style(move |_| container::Style {
        background: Some(Background::Color(p.surface)),
        border: Border {
            color: p.border,
            width: 0.0,
            radius: 0.0.into(),
        },
        ..Default::default()
    })
    .into()
}

fn render_main<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let mut header = column![].spacing(10);
    if let Some(status) = app.status_message.as_deref() {
        header = header.push(
            container(
                row![
                    text(status).font(BODY_FONT).size(13).color(p.text),
                    space().width(Length::Fill),
                    ghost_btn("×", p, Message::DismissStatus),
                ]
                .align_y(Vertical::Center),
            )
            .width(Length::Fill)
            .padding([8, 14])
            .style(move |_| container::Style {
                background: Some(Background::Color(p.surface_alt)),
                border: Border {
                    radius: 8.0.into(),
                    color: p.border,
                    width: 1.0,
                },
                ..Default::default()
            }),
        );
    }

    let body: Element<'_, Message> = match app.tab {
        NavTab::Home => render_home(app, p, s),
        NavTab::Search => render_search(app, p, s),
        NavTab::Library => render_library(app, p, s),
        NavTab::Playlists => render_playlists(app, p, s),
        NavTab::Stats => render_stats(app, p, s),
        NavTab::Settings => render_settings(app, p, s),
    };

    container(
        column![header, scrollable(body).height(Length::Fill)]
            .spacing(12)
            .padding(Padding {
                top: 22.0,
                right: 26.0,
                bottom: 16.0,
                left: 26.0,
            }),
    )
    .width(Length::Fill)
    .height(Length::Fill)
    .into()
}

fn render_home<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let mut col = column![text(s.home).font(DISPLAY_FONT).size(26).color(p.text)].spacing(18);

    if app.history.is_empty() && app.tracks.is_empty() {
        col = col.push(
            container(
                column![
                    text("Music without the bloat.")
                        .font(DISPLAY_FONT)
                        .size(20)
                        .color(p.text),
                    text(s.empty_home).font(BODY_FONT).size(14).color(p.muted),
                    accent_btn(s.search, p, Message::Navigate(NavTab::Search)),
                ]
                .spacing(12),
            )
            .padding(24)
            .width(Length::Fill)
            .style(move |_| card_style(p)),
        );
        return col.into();
    }

    if !app.history.is_empty() {
        col = col.push(text(s.history).font(DISPLAY_FONT).size(17).color(p.text));
        let queue_list = app.history.clone();
        for (idx, t) in app.history.iter().take(8).enumerate() {
            col = col.push(render_track_row(app, t, queue_list.clone(), idx, p));
        }
    }

    if !app.tracks.is_empty() {
        col = col.push(text(s.library).font(DISPLAY_FONT).size(17).color(p.text));
        let queue_list = app.tracks.clone();
        for (idx, t) in app.tracks.iter().take(12).enumerate() {
            col = col.push(render_track_row(app, t, queue_list.clone(), idx, p));
        }
    }

    col.into()
}

fn render_search<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let bar = row![
        text_input(s.search_placeholder, &app.search_query)
            .on_input(Message::SearchInput)
            .on_submit(Message::SubmitSearch)
            .padding([10, 16])
            .size(14)
            .style(move |_t, _st| text_input::Style {
                background: Background::Color(p.surface_alt),
                border: Border {
                    radius: 20.0.into(),
                    color: p.border,
                    width: 1.0,
                },
                icon: p.muted,
                placeholder: p.muted,
                value: p.text,
                selection: p.accent,
            }),
        accent_btn(s.search, p, Message::SubmitSearch),
    ]
    .spacing(10)
    .align_y(Vertical::Center);

    let mut col = column![text(s.search).font(DISPLAY_FONT).size(26).color(p.text), bar].spacing(14);

    if !app.suggestions.is_empty() {
        let mut sug_row = row![].spacing(8);
        for item in app.suggestions.iter().take(5) {
            sug_row = sug_row.push(chip_btn(item, false, p, Message::UseSuggestion(item.clone())));
        }
        col = col.push(sug_row);
    }

    if app.is_searching {
        col = col.push(text("Searching...").font(BODY_FONT).size(13).color(p.muted));
    }

    if !app.local_search_results.is_empty() {
        col = col.push(text(s.local).font(DISPLAY_FONT).size(16).color(p.text));
        let queue_list = app.local_search_results.clone();
        for (idx, t) in app.local_search_results.iter().enumerate() {
            col = col.push(render_track_row(app, t, queue_list.clone(), idx, p));
        }
    }

    if !app.search_results.is_empty() {
        col = col.push(text("YouTube Music").font(DISPLAY_FONT).size(16).color(p.text));
        let queue_list = app.search_results.clone();
        for (idx, t) in app.search_results.iter().enumerate() {
            col = col.push(render_track_row(app, t, queue_list.clone(), idx, p));
        }
    }

    col.into()
}

fn render_library<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let chips = row![
        chip_btn(
            s.all,
            app.library_filter == LibraryFilter::All,
            p,
            Message::SetLibraryFilter(LibraryFilter::All)
        ),
        chip_btn(
            s.liked,
            app.library_filter == LibraryFilter::Liked,
            p,
            Message::SetLibraryFilter(LibraryFilter::Liked)
        ),
        chip_btn(
            s.history,
            app.library_filter == LibraryFilter::History,
            p,
            Message::SetLibraryFilter(LibraryFilter::History)
        ),
        chip_btn(
            s.local,
            app.library_filter == LibraryFilter::Local,
            p,
            Message::SetLibraryFilter(LibraryFilter::Local)
        ),
    ]
    .spacing(8);

    let mut col = column![text(s.library).font(DISPLAY_FONT).size(26).color(p.text), chips].spacing(14);
    if app.tracks.is_empty() {
        col = col.push(text(s.empty_library).font(BODY_FONT).size(14).color(p.muted));
    } else {
        let queue_list = app.tracks.clone();
        for (idx, t) in app.tracks.iter().enumerate() {
            col = col.push(render_track_row(app, t, queue_list.clone(), idx, p));
        }
    }
    col.into()
}

fn render_playlists<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let mut col = column![text(s.playlists).font(DISPLAY_FONT).size(26).color(p.text)].spacing(14);

    if let Some(pid) = app.active_playlist_id {
        let pname = app
            .playlists
            .iter()
            .find(|pl| pl.id == pid)
            .map(|pl| pl.name.as_str())
            .unwrap_or("Playlist");
        col = col.push(
            row![
                ghost_btn("← Back", p, Message::OpenPlaylist(None)),
                text(pname).font(DISPLAY_FONT).size(20).color(p.text),
                space().width(Length::Fill),
                ghost_btn("Delete", p, Message::DeletePlaylist(pid)),
            ]
            .spacing(12)
            .align_y(Vertical::Center),
        );

        let len = app.playlist_entries.len();
        if len == 0 {
            col = col.push(text(s.empty_library).font(BODY_FONT).size(14).color(p.muted));
        } else {
            for (idx, entry) in app.playlist_entries.iter().enumerate() {
                let tid = entry.track.id.clone();
                let dec = entry.repeat_count.saturating_sub(1).max(1);
                let inc = (entry.repeat_count + 1).min(20);
                let up_msg = if idx > 0 {
                    Some(Message::MovePlaylistItem(pid, idx, idx - 1))
                } else {
                    None
                };
                let down_msg = if idx + 1 < len {
                    Some(Message::MovePlaylistItem(pid, idx, idx + 1))
                } else {
                    None
                };

                let mut controls = row![
                    ghost_btn("-", p, Message::ChangePlaylistRepeat(pid, tid.clone(), dec)),
                    text(format!("{}×", entry.repeat_count))
                        .font(MONO_FONT)
                        .size(12)
                        .color(if entry.repeat_count > 1 {
                            p.accent
                        } else {
                            p.muted
                        }),
                    ghost_btn("+", p, Message::ChangePlaylistRepeat(pid, tid.clone(), inc)),
                ]
                .spacing(4)
                .align_y(Vertical::Center);

                if let Some(m) = up_msg {
                    controls = controls.push(ghost_btn("↑", p, m));
                }
                if let Some(m) = down_msg {
                    controls = controls.push(ghost_btn("↓", p, m));
                }
                controls = controls.push(ghost_btn("×", p, Message::RemoveFromPlaylist(pid, tid)));

                let row_card = container(
                    row![
                        render_artwork(app, entry.track.artwork_uri.as_deref(), 42.0, 6.0, p),
                        button(
                            column![
                                text(&entry.track.title).font(BODY_FONT).size(14).color(p.text),
                                text(&entry.track.artist).font(BODY_FONT).size(12).color(p.muted),
                            ]
                            .spacing(2)
                        )
                        .width(Length::Fill)
                        .style(transparent_btn)
                        .on_press(Message::PlayPlaylistEntry(idx)),
                        controls,
                    ]
                    .spacing(12)
                    .align_y(Vertical::Center),
                )
                .padding([8, 12])
                .style(move |_| card_style(p));
                col = col.push(row_card);
            }
        }
        return col.into();
    }

    let create_row = row![
        text_input(s.new_playlist, &app.playlist_name_input)
            .on_input(Message::PlaylistNameInput)
            .on_submit(Message::CreatePlaylist)
            .padding([8, 14])
            .size(14),
        accent_btn(s.create, p, Message::CreatePlaylist),
    ]
    .spacing(10);
    col = col.push(create_row);

    for pl in &app.playlists {
        col = col.push(
            button(
                row![
                    text(&pl.name).font(BODY_FONT).size(15).color(p.text),
                    space().width(Length::Fill),
                    text(format!("{} tracks", pl.track_count))
                        .font(MONO_FONT)
                        .size(12)
                        .color(p.muted),
                ]
                .align_y(Vertical::Center),
            )
            .width(Length::Fill)
            .padding([12, 16])
            .style(move |_t, st| button::Style {
                background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
                    p.surface_alt
                } else {
                    p.surface
                })),
                text_color: p.text,
                border: Border {
                    radius: 10.0.into(),
                    color: p.border,
                    width: 1.0,
                },
                ..Default::default()
            })
            .on_press(Message::OpenPlaylist(Some(pl.id))),
        );
    }

    col.into()
}

fn render_stats<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let chips = row![
        chip_btn(
            s.today,
            app.stats_period == StatsPeriod::Today,
            p,
            Message::SetStatsPeriod(StatsPeriod::Today)
        ),
        chip_btn(
            s.this_week,
            app.stats_period == StatsPeriod::Week,
            p,
            Message::SetStatsPeriod(StatsPeriod::Week)
        ),
        chip_btn(
            s.this_month,
            app.stats_period == StatsPeriod::Month,
            p,
            Message::SetStatsPeriod(StatsPeriod::Month)
        ),
        chip_btn(
            s.all_time,
            app.stats_period == StatsPeriod::AllTime,
            p,
            Message::SetStatsPeriod(StatsPeriod::AllTime)
        ),
    ]
    .spacing(8);

    let mins = app.stats_total_ms / 60_000;
    let total_card = container(
        column![
            text(format!("{mins} min"))
                .font(MONO_FONT)
                .size(32)
                .color(p.accent),
            text(format!("{} · {}", s.stats, app.user_hash_id))
                .font(BODY_FONT)
                .size(13)
                .color(p.muted),
        ]
        .spacing(4),
    )
    .padding(20)
    .width(Length::Fill)
    .style(move |_| card_style(p));

    let mut col = column![
        text(s.stats).font(DISPLAY_FONT).size(26).color(p.text),
        chips,
        total_card
    ]
    .spacing(14);

    for (idx, item) in app.stats_items.iter().enumerate() {
        col = col.push(
            container(
                row![
                    text(format!("{:02}", idx + 1))
                        .font(MONO_FONT)
                        .size(13)
                        .color(p.muted),
                    render_artwork(app, item.artwork_uri.as_deref(), 40.0, 6.0, p),
                    column![
                        text(&item.title).font(BODY_FONT).size(14).color(p.text),
                        text(&item.artist).font(BODY_FONT).size(12).color(p.muted),
                    ]
                    .width(Length::Fill)
                    .spacing(2),
                    text(format!(
                        "{}× · {}",
                        item.play_count,
                        format_duration_ms(item.total_ms)
                    ))
                    .font(MONO_FONT)
                    .size(12)
                    .color(p.muted),
                ]
                .spacing(12)
                .align_y(Vertical::Center),
            )
            .padding([8, 12])
            .style(move |_| card_style(p)),
        );
    }

    col.into()
}

fn render_settings<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let cache_mb = (app.cache_bytes as f64) / (1024.0 * 1024.0);
    let general = container(
        column![
            setting_row(
                s.appearance,
                ghost_btn(app.theme.label(app.lang), p, Message::CycleTheme),
                p
            ),
            setting_row(
                s.language,
                ghost_btn(app.lang.code(), p, Message::ToggleLanguage),
                p
            ),
            setting_row(
                s.audio_quality,
                ghost_btn(app.quality.label(), p, Message::CycleQuality),
                p
            ),
            setting_row(
                s.cache_size,
                row![
                    text(format!("{cache_mb:.1} MB"))
                        .font(MONO_FONT)
                        .size(13)
                        .color(p.muted),
                    ghost_btn(s.clear_cache, p, Message::ClearCache),
                ]
                .spacing(10)
                .align_y(Vertical::Center)
                .into(),
                p
            ),
            setting_row(
                s.user_id,
                text(&app.user_hash_id)
                    .font(MONO_FONT)
                    .size(13)
                    .color(p.accent)
                    .into(),
                p
            ),
        ]
        .spacing(10),
    )
    .padding(18)
    .width(Length::Fill)
    .style(move |_| card_style(p));

    let mut folders_col = column![
        text(s.local_folders)
            .font(DISPLAY_FONT)
            .size(16)
            .color(p.text),
        row![
            text_input("/path/to/music", &app.folder_input)
                .on_input(Message::FolderInput)
                .on_submit(Message::AddFolder)
                .padding([8, 12])
                .size(13),
            accent_btn(s.add_folder, p, Message::AddFolder),
            ghost_btn(s.rescan, p, Message::RescanFolders),
        ]
        .spacing(8),
    ]
    .spacing(10);

    for (idx, f) in app.local_folders.iter().enumerate() {
        folders_col = folders_col.push(
            row![
                text(f).font(MONO_FONT).size(12).color(p.muted),
                space().width(Length::Fill),
                ghost_btn("×", p, Message::RemoveFolder(idx)),
            ]
            .align_y(Vertical::Center),
        );
    }

    let folders_card = container(folders_col)
        .padding(18)
        .width(Length::Fill)
        .style(move |_| card_style(p));

    let about_card = container(
        column![
            text(s.about).font(DISPLAY_FONT).size(16).color(p.text),
            text("Sonora Desktop v0.0.22 · Apache-2.0 · Rust + iced")
                .font(BODY_FONT)
                .size(13)
                .color(p.muted),
            text(s.sync_soon).font(BODY_FONT).size(13).color(p.accent),
        ]
        .spacing(6),
    )
    .padding(18)
    .width(Length::Fill)
    .style(move |_| card_style(p));

    column![
        text(s.settings).font(DISPLAY_FONT).size(26).color(p.text),
        general,
        folders_card,
        about_card
    ]
    .spacing(16)
    .into()
}

fn render_right_panel<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let header_title = if app.right_panel == RightPanel::Lyrics {
        s.lyrics
    } else {
        s.queue
    };

    let mut content = column![].spacing(8);
    if app.right_panel == RightPanel::Queue {
        if app.queue.items.is_empty() {
            content = content.push(text(s.empty_queue).font(BODY_FONT).size(13).color(p.muted));
        } else {
            content = content.push(ghost_btn("Clear queue", p, Message::ClearQueue));
            for (idx, t) in app.queue.items.iter().enumerate() {
                let is_cur = app.queue.current_index == Some(idx);
                let target_rep = app.queue.repeat_targets.get(idx).copied().unwrap_or(1);
                let badge = if target_rep > 1 {
                    format!("{}×", target_rep)
                } else {
                    String::new()
                };
                content = content.push(
                    row![
                        button(
                            column![
                                text(&t.title)
                                    .font(BODY_FONT)
                                    .size(13)
                                    .color(if is_cur { p.accent } else { p.text }),
                                text(&t.artist).font(BODY_FONT).size(11).color(p.muted),
                            ]
                            .spacing(2)
                        )
                        .width(Length::Fill)
                        .style(transparent_btn)
                        .on_press(Message::JumpToQueueIndex(idx)),
                        text(badge).font(MONO_FONT).size(11).color(p.accent),
                        ghost_btn("×", p, Message::RemoveFromQueue(idx)),
                    ]
                    .spacing(6)
                    .align_y(Vertical::Center),
                );
            }
        }
    } else if app.lyrics_loading {
        content = content.push(text("Loading lyrics...").font(BODY_FONT).size(13).color(p.muted));
    } else if app.lyrics_lines.is_empty() {
        content = content.push(text(s.no_lyrics).font(BODY_FONT).size(13).color(p.muted));
    } else {
        let active_idx = app.active_lyric_index();
        for (idx, line) in app.lyrics_lines.iter().enumerate() {
            let is_active = active_idx == Some(idx);
            let txt = text(&line.text)
                .font(if is_active { DISPLAY_FONT } else { BODY_FONT })
                .size(if is_active { 16 } else { 14 })
                .color(if is_active { p.accent } else { p.muted });
            if let Some(ts) = line.time_ms {
                content = content.push(
                    button(txt)
                        .width(Length::Fill)
                        .style(transparent_btn)
                        .on_press(Message::SeekToMs(ts)),
                );
            } else {
                content = content.push(txt);
            }
        }
    }

    container(
        column![
            row![
                text(header_title).font(DISPLAY_FONT).size(16).color(p.text),
                space().width(Length::Fill),
                ghost_btn("×", p, Message::TogglePanel(RightPanel::None)),
            ]
            .align_y(Vertical::Center),
            scrollable(content).height(Length::Fill),
        ]
        .spacing(12)
        .padding(16),
    )
    .width(300)
    .height(Length::Fill)
    .style(move |_| container::Style {
        background: Some(Background::Color(p.surface)),
        ..Default::default()
    })
    .into()
}

fn render_player_bar<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let cur = app.queue.current();
    let title = cur.map(|t| t.title.as_str()).unwrap_or("Nothing playing");
    let artist = if app.is_loading_stream {
        "Loading stream..."
    } else {
        cur.map(|t| t.artist.as_str()).unwrap_or("Sonora Desktop")
    };

    let left = row![
        render_artwork(app, cur.and_then(|t| t.artwork_uri.as_deref()), 48.0, 6.0, p),
        column![
            text(title).font(BODY_FONT).size(14).color(p.text),
            text(artist).font(BODY_FONT).size(12).color(p.muted),
        ]
        .spacing(2)
        .width(190),
    ]
    .spacing(12)
    .align_y(Vertical::Center);

    let play_label = if app.is_playing { s.pause } else { s.play };
    let transport = row![
        ghost_btn(
            if app.queue.shuffle { "Shf*" } else { "Shf" },
            p,
            Message::ToggleShuffle
        ),
        ghost_btn("Prev", p, Message::SkipPrevious),
        button(
            text(play_label)
                .font(BODY_FONT)
                .size(13)
                .color(p.accent_ink),
        )
        .padding([8, 18])
        .style(move |_t, _st| button::Style {
            background: Some(Background::Color(p.accent)),
            text_color: p.accent_ink,
            border: Border {
                radius: 20.0.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .on_press(Message::TogglePlayPause),
        ghost_btn("Next", p, Message::SkipNext),
        ghost_btn(app.queue.repeat_mode.label(), p, Message::CycleRepeat),
    ]
    .spacing(6)
    .align_y(Vertical::Center);

    let max_ms = app.duration_ms.max(1) as f32;
    let cur_ms = (app.position_ms as f32).min(max_ms);
    let seek_row = row![
        text(format_duration_ms(app.position_ms))
            .font(MONO_FONT)
            .size(11)
            .color(p.muted),
        slider(0.0..=max_ms, cur_ms, Message::Seek).width(Length::Fill),
        text(format_duration_ms(app.duration_ms))
            .font(MONO_FONT)
            .size(11)
            .color(p.muted),
    ]
    .spacing(8)
    .align_y(Vertical::Center);

    let center = column![transport, seek_row]
        .spacing(4)
        .align_x(Horizontal::Center)
        .width(Length::Fill);

    let right = row![
        chip_btn(
            s.lyrics,
            app.right_panel == RightPanel::Lyrics,
            p,
            Message::TogglePanel(RightPanel::Lyrics)
        ),
        chip_btn(
            s.queue,
            app.right_panel == RightPanel::Queue,
            p,
            Message::TogglePanel(RightPanel::Queue)
        ),
        slider(0.0..=1.0, app.volume, Message::VolumeChanged).width(80),
    ]
    .spacing(8)
    .align_y(Vertical::Center);

    container(
        row![left, center, right]
            .spacing(16)
            .align_y(Vertical::Center),
    )
    .width(Length::Fill)
    .padding([12, 20])
    .style(move |_| container::Style {
        background: Some(Background::Color(p.surface)),
        border: Border {
            color: p.border,
            width: 1.0,
            radius: 0.0.into(),
        },
        ..Default::default()
    })
    .into()
}

fn render_track_row<'a>(
    app: &'a SonoraApp,
    track: &'a Track,
    queue_list: Vec<Track>,
    idx: usize,
    p: Palette,
) -> Element<'a, Message> {
    let is_active = app.queue.current().map(|c| c.id == track.id).unwrap_or(false);
    let play_msg = Message::PlayTrack {
        track: track.clone(),
        queue: queue_list,
        start_index: idx,
        repeat_counts: Vec::new(),
    };
    let like_label = if track.is_liked { "♥" } else { "♡" };

    let mut actions = row![
        ghost_btn(like_label, p, Message::ToggleLike(track.clone())),
        ghost_btn("+Q", p, Message::AddToQueue(track.clone())),
    ]
    .spacing(4)
    .align_y(Vertical::Center);

    if let Some(first_pl) = app.playlists.first() {
        actions = actions.push(ghost_btn(
            "+PL",
            p,
            Message::AddTrackToPlaylist(first_pl.id, track.clone()),
        ));
    }

    container(
        row![
            render_artwork(app, track.artwork_uri.as_deref(), 44.0, 6.0, p),
            button(
                column![
                    text(&track.title)
                        .font(BODY_FONT)
                        .size(14)
                        .color(if is_active { p.accent } else { p.text }),
                    text(format!("{} · {}", track.artist, track.source.label()))
                        .font(BODY_FONT)
                        .size(12)
                        .color(p.muted),
                ]
                .spacing(2)
            )
            .width(Length::Fill)
            .style(transparent_btn)
            .on_press(play_msg),
            text(format_duration_ms(track.duration_ms))
                .font(MONO_FONT)
                .size(12)
                .color(p.muted),
            actions,
        ]
        .spacing(12)
        .align_y(Vertical::Center),
    )
    .padding([6, 10])
    .style(move |_| container::Style {
        background: Some(Background::Color(if is_active {
            p.surface_alt
        } else {
            p.surface
        })),
        border: Border {
            radius: 8.0.into(),
            ..Default::default()
        },
        ..Default::default()
    })
    .into()
}

fn render_artwork<'a>(
    app: &'a SonoraApp,
    uri: Option<&str>,
    size: f32,
    radius: f32,
    p: Palette,
) -> Element<'a, Message> {
    if let Some(handle) = uri.and_then(|u| app.artwork_cache.get(u)) {
        return container(
            iced_image::Image::new(handle.clone())
                .width(size)
                .height(size)
                .content_fit(iced::ContentFit::Cover),
        )
        .width(size)
        .height(size)
        .style(move |_| container::Style {
            border: Border {
                radius: radius.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .into();
    }

    container(text("♪").size(size * 0.42).color(p.muted))
        .width(size)
        .height(size)
        .center_x(size)
        .center_y(size)
        .style(move |_| container::Style {
            background: Some(Background::Color(p.surface_alt)),
            border: Border {
                radius: radius.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .into()
}

fn setting_row<'a>(
    label: &'static str,
    control: Element<'a, Message>,
    p: Palette,
) -> Element<'a, Message> {
    row![
        text(label).font(BODY_FONT).size(14).color(p.text),
        space().width(Length::Fill),
        control,
    ]
    .align_y(Vertical::Center)
    .into()
}

fn card_style(p: Palette) -> container::Style {
    container::Style {
        background: Some(Background::Color(p.surface)),
        border: Border {
            radius: 12.0.into(),
            color: p.border,
            width: 1.0,
        },
        ..Default::default()
    }
}

fn transparent_btn(_theme: &Theme, _status: button::Status) -> button::Style {
    button::Style {
        background: None,
        ..Default::default()
    }
}

fn ghost_btn<'a>(label: &'a str, p: Palette, msg: Message) -> Element<'a, Message> {
    button(text(label).font(BODY_FONT).size(12).color(p.muted))
        .padding([6, 10])
        .style(move |_t, st| button::Style {
            background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
                p.surface_alt
            } else {
                Color::TRANSPARENT
            })),
            text_color: p.text,
            border: Border {
                radius: 8.0.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .on_press(msg)
        .into()
}

fn accent_btn<'a>(label: &'a str, p: Palette, msg: Message) -> Element<'a, Message> {
    button(text(label).font(BODY_FONT).size(13).color(p.accent_ink))
        .padding([8, 16])
        .style(move |_t, _st| button::Style {
            background: Some(Background::Color(p.accent)),
            text_color: p.accent_ink,
            border: Border {
                radius: 18.0.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .on_press(msg)
        .into()
}

fn chip_btn<'a>(label: &'a str, active: bool, p: Palette, msg: Message) -> Element<'a, Message> {
    button(
        text(label)
            .font(BODY_FONT)
            .size(12)
            .color(if active { p.accent_ink } else { p.text }),
    )
    .padding([6, 12])
    .style(move |_t, _st| button::Style {
        background: Some(Background::Color(if active {
            p.accent
        } else {
            p.surface_alt
        })),
        text_color: if active { p.accent_ink } else { p.text },
        border: Border {
            radius: 16.0.into(),
            ..Default::default()
        },
        ..Default::default()
    })
    .on_press(msg)
    .into()
}
