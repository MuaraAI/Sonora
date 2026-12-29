use crate::app::{
    LibraryFilter, Message, NavTab, RightPanel, SonoraApp, StatsSourceFilter,
};
use crate::audio::eq::{EqPreset, EQ_LABELS};
use crate::domain::models::{format_duration_ms, RepeatMode, StatsPeriod, Track};
use crate::icons;
use crate::theme::{Palette, Strings, BODY_FONT, DISPLAY_FONT, MONO_FONT};
use iced::alignment::{Horizontal, Vertical};
use iced::widget::{
    button, column, container, image as iced_image, responsive, row, scrollable, slider, space,
    text, text_input, tooltip,
};
use iced::{Background, Border, Color, Element, Length, Padding, Theme};
use std::time::Duration;

pub fn render_root(app: &SonoraApp) -> Element<'_, Message> {
    responsive(move |size| {
        let compact = size.width < 900.0;
        let p = Palette::for_theme(app.theme);
        let s = Strings::for_lang(app.lang);

        let sidebar = render_sidebar(app, p, &s, compact);
        let main_area = render_main(app, p, &s, size.width);

        let mut body_row = row![sidebar, main_area].height(Length::Fill);
        if app.right_panel != RightPanel::None && app.tab != NavTab::NowPlaying && !compact {
            body_row = body_row.push(render_right_panel(app, p, &s));
        }

        let player_bar = render_player_bar(app, p, &s, compact);

        container(column![body_row, player_bar].height(Length::Fill))
            .width(Length::Fill)
            .height(Length::Fill)
            .style(move |_| container::Style {
                background: Some(Background::Color(p.bg)),
                text_color: Some(p.text),
                ..Default::default()
            })
            .into()
    })
    .into()
}

fn render_sidebar<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    compact: bool,
) -> Element<'a, Message> {
    if compact {
        let nav_items: [(NavTab, &'static [u8], &'static str); 6] = [
            (NavTab::Home, icons::HOME_SVG, s.home),
            (NavTab::Search, icons::SEARCH_SVG, s.search),
            (NavTab::Library, icons::LIBRARY_SVG, s.library),
            (NavTab::Playlists, icons::PLAYLIST_SVG, s.playlists),
            (NavTab::Stats, icons::STATS_SVG, s.stats),
            (NavTab::Settings, icons::SETTINGS_SVG, s.settings),
        ];
        let mut nav_col = column![
            container(icons::logo_mark(34.0))
                .width(Length::Fill)
                .center_x(Length::Fill),
            space().height(8),
        ]
        .spacing(6);
        for (tab, icon_bytes, label) in nav_items {
            let active = app.tab == tab || (app.tab == NavTab::NowPlaying && app.prev_tab == tab);
            let fg = if active { p.accent_ink } else { p.muted };
            let btn = button(
                container(icons::tinted(icon_bytes, 19.0, fg)).center_x(Length::Fill),
            )
            .width(Length::Fill)
            .padding([11, 0])
            .style(move |_theme: &Theme, status| button::Style {
                background: Some(Background::Color(if active {
                    p.accent
                } else if matches!(status, button::Status::Hovered) {
                    p.surface_alt
                } else {
                    Color::TRANSPARENT
                })),
                text_color: fg,
                border: Border {
                    radius: 10.0.into(),
                    ..Default::default()
                },
                ..Default::default()
            })
            .on_press(Message::Navigate(tab));
            nav_col = nav_col.push(tip(btn, label, p, tooltip::Position::Right));
        }
        let footer = button(text("0.22").font(MONO_FONT).size(10).color(p.muted))
            .padding([2, 4])
            .style(move |_t, st| ghost_style(p, st))
            .on_press(Message::OpenUrl(crate::app::RELEASES_URL));
        return container(
            column![nav_col, space().height(Length::Fill), footer]
                .align_x(Horizontal::Center)
                .padding(Padding {
                    top: 18.0,
                    right: 8.0,
                    bottom: 14.0,
                    left: 8.0,
                })
                .height(Length::Fill),
        )
        .width(64)
        .height(Length::Fill)
        .style(move |_| container::Style {
            background: Some(Background::Color(p.surface)),
            ..Default::default()
        })
        .into();
    }

    // Full Spotify-style left sidebar: Top nav card + Your Library panel + clickable footer
    let top_nav_item = |tab: NavTab, icon_bytes: &'static [u8], label: &'static str| {
        let active = app.tab == tab || (app.tab == NavTab::NowPlaying && app.prev_tab == tab);
        let fg = if active { p.accent_ink } else { p.text };
        button(
            row![
                icons::tinted(icon_bytes, 18.0, fg),
                text(label).font(BODY_FONT).size(14).color(fg),
            ]
            .spacing(12)
            .align_y(Vertical::Center),
        )
        .width(Length::Fill)
        .padding([10, 12])
        .style(move |_t: &Theme, st| button::Style {
            background: Some(Background::Color(if active {
                p.accent
            } else if matches!(st, button::Status::Hovered) {
                p.surface_alt
            } else {
                Color::TRANSPARENT
            })),
            text_color: fg,
            border: Border {
                radius: 10.0.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .on_press(Message::Navigate(tab))
    };

    let brand = row![
        icons::logo_mark(30.0),
        text("sonora").font(DISPLAY_FONT).size(20).color(p.text),
    ]
    .spacing(10)
    .align_y(Vertical::Center);

    let top_card = container(
        column![
            brand,
            space().height(4),
            top_nav_item(NavTab::Home, icons::HOME_SVG, s.home),
            top_nav_item(NavTab::Search, icons::SEARCH_SVG, s.search),
        ]
        .spacing(4),
    )
    .padding(12)
    .width(Length::Fill)
    .style(move |_| card_style(p));

    let lib_header = row![
        button(
            row![
                icons::tinted(
                    icons::LIBRARY_SVG,
                    17.0,
                    if app.tab == NavTab::Library {
                        p.accent
                    } else {
                        p.muted
                    }
                ),
                text(s.library)
                    .font(DISPLAY_FONT)
                    .size(14)
                    .color(if app.tab == NavTab::Library {
                        p.text
                    } else {
                        p.muted
                    }),
            ]
            .spacing(8)
            .align_y(Vertical::Center),
        )
        .style(transparent_btn)
        .on_press(Message::Navigate(NavTab::Library)),
        space().width(Length::Fill),
        tip(
            icon_btn(
                icons::PLUS_SVG,
                16.0,
                p.muted,
                p,
                Message::Navigate(NavTab::Playlists),
            ),
            s.playlists,
            p,
            tooltip::Position::Top,
        ),
    ]
    .align_y(Vertical::Center);

    let quick_pills = row![
        chip_btn(
            s.liked,
            app.tab == NavTab::Library && app.library_filter == LibraryFilter::Liked,
            p,
            Message::SetLibraryFilter(LibraryFilter::Liked)
        ),
        chip_btn(
            s.local,
            app.tab == NavTab::Library && app.library_filter == LibraryFilter::Local,
            p,
            Message::SetLibraryFilter(LibraryFilter::Local)
        ),
    ]
    .spacing(6);

    let mut pl_col = column![].spacing(4);
    if app.playlists.is_empty() {
        pl_col = pl_col.push(
            button(
                text(s.new_playlist)
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.muted),
            )
            .padding([8, 6])
            .width(Length::Fill)
            .style(move |_t, st| ghost_style(p, st))
            .on_press(Message::Navigate(NavTab::Playlists)),
        );
    } else {
        for pl in &app.playlists {
            let active = app.tab == NavTab::Playlists && app.active_playlist_id == Some(pl.id);
            let pinned = app.pinned_playlist_ids.contains(&pl.id);
            pl_col = pl_col.push(
                button(
                    row![
                        render_playlist_cover(app, &pl.artworks, 36.0, 6.0, p),
                        column![
                            text(truncate_chars(
                                &if pinned {
                                    format!("★ {}", pl.name)
                                } else {
                                    pl.name.clone()
                                },
                                18
                            ))
                            .font(BODY_FONT)
                            .size(13)
                            .color(if active { p.accent } else { p.text }),
                            text(format!("{} tracks", pl.track_count))
                                .font(MONO_FONT)
                                .size(10)
                                .color(p.muted),
                        ]
                        .spacing(1),
                    ]
                    .spacing(10)
                    .align_y(Vertical::Center),
                )
                .width(Length::Fill)
                .padding([5, 6])
                .style(move |_t, st| button::Style {
                    background: Some(Background::Color(if active {
                        p.surface_alt
                    } else if matches!(st, button::Status::Hovered) {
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
                .on_press(Message::OpenPlaylist(Some(pl.id))),
            );
        }
    }

    let lib_card = container(
        column![
            lib_header,
            quick_pills,
            styled_scroll(pl_col, p).height(Length::Fill),
        ]
        .spacing(10),
    )
    .padding(12)
    .width(Length::Fill)
    .height(Length::Fill)
    .style(move |_| card_style(p));

    let footer = row![
        button(text("v0.0.22").font(MONO_FONT).size(11).color(p.muted))
            .padding([2, 4])
            .style(move |_t, st| ghost_style(p, st))
            .on_press(Message::OpenUrl(crate::app::RELEASES_URL)),
        text("·").font(MONO_FONT).size(11).color(p.muted),
        button(text("Apache-2.0").font(MONO_FONT).size(11).color(p.muted))
            .padding([2, 4])
            .style(move |_t, st| ghost_style(p, st))
            .on_press(Message::OpenUrl(crate::app::LICENSE_URL)),
    ]
    .spacing(2)
    .align_y(Vertical::Center);

    container(
        column![top_card, lib_card, footer]
            .spacing(8)
            .padding(Padding {
                top: 8.0,
                right: 0.0,
                bottom: 8.0,
                left: 8.0,
            })
            .height(Length::Fill),
    )
    .width(244)
    .height(Length::Fill)
    .into()
}

fn render_main<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    win_width: f32,
) -> Element<'a, Message> {
    // Spotify-style top bar: Stats & Profile/Settings pills right at the top-right
    let profile_label = if app.profile_name.trim().is_empty() {
        s.settings
    } else {
        app.profile_name.trim()
    };
    let top_bar = row![
        space().width(Length::Fill),
        chip_btn(
            s.stats,
            app.tab == NavTab::Stats,
            p,
            Message::Navigate(NavTab::Stats)
        ),
        button(
            row![
                render_artwork(app, app.profile_avatar_uri.as_deref(), 22.0, 11.0, p),
                text(truncate_chars(profile_label, 14))
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.text),
            ]
            .spacing(6)
            .align_y(Vertical::Center),
        )
        .padding([4, 10])
        .style(move |_t, st| button::Style {
            background: Some(Background::Color(if app.tab == NavTab::Settings {
                p.surface_alt
            } else if matches!(st, button::Status::Hovered) {
                p.surface_alt
            } else {
                p.surface
            })),
            text_color: p.text,
            border: Border {
                radius: 16.0.into(),
                color: p.border,
                width: 1.0,
            },
            ..Default::default()
        })
        .on_press(Message::Navigate(NavTab::Settings)),
    ]
    .spacing(8)
    .align_y(Vertical::Center);

    let mut header = column![top_bar].spacing(8);
    if let Some(status) = app.status_message.as_deref() {
        header = header.push(
            container(
                row![
                    text(status).font(BODY_FONT).size(13).color(p.text),
                    space().width(Length::Fill),
                    icon_btn(icons::CLOSE_SVG, 14.0, p.muted, p, Message::DismissStatus),
                ]
                .align_y(Vertical::Center),
            )
            .width(Length::Fill)
            .padding([8, 14])
            .style(move |_| card_style_alt(p)),
        );
    }

    if let Some(target_track) = app.picker_track.clone() {
        header = header.push(render_playlist_picker(app, target_track, p, s));
    }

    if app.edit_track_id.is_some() {
        header = header.push(render_edit_track_card(app, p));
    }

    let body: Element<'_, Message> = match app.tab {
        NavTab::Home => render_home(app, p, s, win_width),
        NavTab::Search => render_search(app, p, s),
        NavTab::Library => render_library(app, p, s, win_width),
        NavTab::Playlists => render_playlists(app, p, s),
        NavTab::Stats => render_stats(app, p, s),
        NavTab::Settings => render_settings(app, p, s),
        NavTab::NowPlaying => render_now_playing(app, p, s, win_width),
        NavTab::ArtistDetail => render_artist_detail(app, p, s),
    };

    container(
        column![header, styled_scroll(body, p).height(Length::Fill)]
            .spacing(10)
            .padding(Padding {
                top: 12.0,
                right: 20.0,
                bottom: 12.0,
                left: 20.0,
            }),
    )
    .width(Length::Fill)
    .height(Length::Fill)
    .into()
}

fn render_playlist_picker<'a>(
    app: &'a SonoraApp,
    target: Track,
    p: Palette,
    s: &Strings,
) -> Element<'a, Message> {
    let mut col = column![
        row![
            text(format!("{} — {}", s.add_to_playlist, target.title))
                .font(DISPLAY_FONT)
                .size(14)
                .color(p.text),
            space().width(Length::Fill),
            icon_btn(
                icons::CLOSE_SVG,
                14.0,
                p.muted,
                p,
                Message::OpenPlaylistPicker(None)
            ),
        ]
        .align_y(Vertical::Center),
        row![
            styled_input(
                s.new_playlist,
                &app.playlist_name_input,
                p,
                Message::PlaylistNameInput,
                Message::CreatePlaylist
            ),
            accent_btn(s.create, p, Message::CreatePlaylist),
        ]
        .spacing(8),
    ]
    .spacing(8);

    if !app.playlists.is_empty() {
        let mut chips = row![].spacing(8);
        for pl in app.playlists.iter().take(6) {
            chips = chips.push(chip_btn(
                &pl.name,
                false,
                p,
                Message::AddTrackToPlaylist(pl.id, target.clone()),
            ));
        }
        col = col.push(chips);
    }

    container(col)
        .padding(14)
        .width(Length::Fill)
        .style(move |_| container::Style {
            background: Some(Background::Color(p.surface)),
            border: Border {
                radius: 12.0.into(),
                color: p.accent,
                width: 1.0,
            },
            ..Default::default()
        })
        .into()
}

fn render_home<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    win_width: f32,
) -> Element<'a, Message> {
    let title_row = row![
        text(s.home).font(DISPLAY_FONT).size(26).color(p.text),
        space().width(Length::Fill),
        button(
            row![
                icons::tinted(icons::REFRESH_SVG, 15.0, p.muted),
                text("Refresh").font(BODY_FONT).size(12).color(p.muted),
            ]
            .spacing(6)
            .align_y(Vertical::Center),
        )
        .padding([6, 12])
        .style(move |_t, st| ghost_style(p, st))
        .on_press(Message::RefreshDiscovery),
    ]
    .align_y(Vertical::Center);

    let mut col = column![title_row].spacing(18);

    if !app.history.is_empty() {
        col = col.push(
            text(s.continue_listening)
                .font(DISPLAY_FONT)
                .size(16)
                .color(p.text),
        );
        let cards_per_row = if win_width >= 1100.0 { 4 } else { 3 };
        let mut cards = row![].spacing(12);
        let hist_q = app.history.clone();
        for (idx, t) in app.history.iter().take(cards_per_row).enumerate() {
            cards = cards.push(render_home_card(app, t, hist_q.clone(), idx, p));
        }
        col = col.push(cards);
    }

    let artists = app.home_artists();
    if !artists.is_empty() {
        col = col.push(text(s.artists).font(DISPLAY_FONT).size(16).color(p.text));
        let mut strip = row![].spacing(14);
        let count = if win_width >= 1100.0 { 7 } else { 5 };
        for (name, art) in artists.into_iter().take(count) {
            let short = truncate_chars(&name, 14);
            strip = strip.push(
                button(
                    column![
                        render_artwork(app, art.as_deref(), 62.0, 31.0, p),
                        text(short).font(BODY_FONT).size(12).color(p.text),
                    ]
                    .spacing(6)
                    .align_x(Horizontal::Center),
                )
                .style(transparent_btn)
                .on_press(Message::OpenArtist(name, art)),
            );
        }
        col = col.push(strip);
    }

    col = col.push(text(s.discover).font(DISPLAY_FONT).size(16).color(p.text));
    if app.discovery_loading && app.discovery_tracks.is_empty() {
        col = col.push(text("Loading YouTube Music picks...").font(BODY_FONT).size(13).color(p.muted));
    } else if app.discovery_tracks.is_empty() && app.tracks.is_empty() {
        col = col.push(
            container(
                column![
                    text(s.empty_home).font(BODY_FONT).size(14).color(p.muted),
                    row![
                        accent_btn(s.search, p, Message::Navigate(NavTab::Search)),
                        ghost_btn(s.scan_music, p, Message::AddDefaultMusicFolder),
                    ]
                    .spacing(10),
                ]
                .spacing(12),
            )
            .padding(20)
            .width(Length::Fill)
            .style(move |_| card_style(p)),
        );
    } else {
        let list = if !app.discovery_tracks.is_empty() {
            &app.discovery_tracks
        } else {
            &app.tracks
        };
        let queue_list = list.clone();
        for (idx, t) in list.iter().take(14).enumerate() {
            col = col.push(render_track_row(app, t, queue_list.clone(), idx, p));
        }
    }

    if !app.stats_top_artists.is_empty() {
        col = col.push(text(s.top_artists).font(DISPLAY_FONT).size(17).color(p.text));
        let mut arow = row![].spacing(8);
        for (artist, ms, plays) in app.stats_top_artists.iter().take(4) {
            arow = arow.push(
                container(
                    column![
                        text(truncate_chars(artist, 18)).font(BODY_FONT).size(13).color(p.text),
                        text(format!("{plays}× · {}", format_duration_ms(*ms)))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.muted),
                    ]
                    .spacing(2),
                )
                .padding([10, 12])
                .style(move |_| card_style(p)),
            );
        }
        col = col.push(arow);
    }

    col.into()
}

fn render_home_card<'a>(
    app: &'a SonoraApp,
    track: &'a Track,
    queue_list: Vec<Track>,
    idx: usize,
    p: Palette,
) -> Element<'a, Message> {
    button(
        container(
            column![
                render_artwork(app, track.artwork_uri.as_deref(), 118.0, 8.0, p),
                text(truncate_chars(&track.title, 20))
                    .font(BODY_FONT)
                    .size(13)
                    .color(p.text),
                text(truncate_chars(&track.artist, 18))
                    .font(BODY_FONT)
                    .size(11)
                    .color(p.muted),
            ]
            .spacing(6),
        )
        .padding(10)
        .style(move |_| card_style(p)),
    )
    .style(transparent_btn)
    .on_press(Message::PlayTrack {
        track: track.clone(),
        queue: queue_list,
        start_index: idx,
        repeat_counts: Vec::new(),
    })
    .into()
}

fn render_search<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let bar = row![
        styled_input(
            s.search_placeholder,
            &app.search_query,
            p,
            Message::SearchInput,
            Message::SubmitSearch
        ),
        accent_btn(s.search, p, Message::SubmitSearch),
    ]
    .spacing(10)
    .align_y(Vertical::Center);

    let mut col = column![text(s.search).font(DISPLAY_FONT).size(26).color(p.text), bar].spacing(12);

    let categories = [
        "Top Hits Indonesia",
        "Pop",
        "Lo-Fi",
        "Chill",
        "Acoustic",
        "Rock",
        "Jazz",
        "EDM",
    ];
    let mut cat_row = row![].spacing(6);
    for cat in categories.iter().take(6) {
        cat_row = cat_row.push(chip_btn(cat, false, p, Message::UseSuggestion((*cat).to_string())));
    }
    col = col.push(cat_row);

    if !app.search_history.is_empty() && app.suggestions.is_empty() {
        let mut hist_row = row![
            text(s.recent_searches).font(BODY_FONT).size(12).color(p.muted),
            space().width(Length::Fill),
            ghost_btn(s.clear_cache, p, Message::ClearSearchHistory),
        ]
        .align_y(Vertical::Center);
        let _ = &mut hist_row;
        col = col.push(hist_row);
        let mut hchips = row![].spacing(6);
        for h in app.search_history.iter().take(5) {
            hchips = hchips.push(chip_btn(h, false, p, Message::UseSuggestion(h.clone())));
        }
        col = col.push(hchips);
    }

    if !app.suggestions.is_empty() {
        let mut sug_row = row![].spacing(8);
        for item in app.suggestions.iter().take(5) {
            sug_row = sug_row.push(chip_btn(item, false, p, Message::UseSuggestion(item.clone())));
        }
        col = col.push(sug_row);
    }

    if app.is_searching {
        col = col.push(text("Searching YouTube Music...").font(BODY_FONT).size(13).color(p.muted));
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

    if !app.stats_top_artists.is_empty() {
        col = col.push(text(s.top_artists).font(DISPLAY_FONT).size(17).color(p.text));
        let mut arow = row![].spacing(8);
        for (artist, ms, plays) in app.stats_top_artists.iter().take(4) {
            arow = arow.push(
                container(
                    column![
                        text(truncate_chars(artist, 18)).font(BODY_FONT).size(13).color(p.text),
                        text(format!("{plays}× · {}", format_duration_ms(*ms)))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.muted),
                    ]
                    .spacing(2),
                )
                .padding([10, 12])
                .style(move |_| card_style(p)),
            );
        }
        col = col.push(arow);
    }

    col.into()
}

fn render_library<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    win_width: f32,
) -> Element<'a, Message> {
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
            s.downloads,
            app.library_filter == LibraryFilter::Downloads,
            p,
            Message::SetLibraryFilter(LibraryFilter::Downloads)
        ),
        chip_btn(
            s.local,
            app.library_filter == LibraryFilter::Local,
            p,
            Message::SetLibraryFilter(LibraryFilter::Local)
        ),
        space().width(Length::Fill),
        chip_btn(
            if app.select_mode { "Done" } else { "Select" },
            app.select_mode,
            p,
            Message::ToggleSelectMode
        ),
        ghost_btn(app.library_sort.label(), p, Message::CycleLibrarySort),
        icon_btn(
            if app.library_grid {
                icons::LIST_SVG
            } else {
                icons::GRID_SVG
            },
            16.0,
            p.muted,
            p,
            Message::ToggleLibraryGrid
        ),
    ]
    .spacing(8)
    .align_y(Vertical::Center);

    let mut col =
        column![text(s.library).font(DISPLAY_FONT).size(26).color(p.text), chips].spacing(14);
    if app.select_mode {
        let count = app.selected_track_ids.len();
        col = col.push(
            container(
                row![
                    text(format!("{count} selected"))
                        .font(MONO_FONT)
                        .size(12)
                        .color(p.text),
                    space().width(Length::Fill),
                    chip_btn("Like", count > 0, p, Message::BulkLikeSelected),
                    ghost_btn("Delete", p, Message::BulkDeleteSelected),
                ]
                .spacing(8)
                .align_y(Vertical::Center),
            )
            .padding([8, 12])
            .style(move |_| card_style_alt(p)),
        );
    }
    if let Some(tid) = app.confirm_delete_track.clone() {
        col = col.push(
            container(
                row![
                    text("Delete this track from library?")
                        .font(BODY_FONT)
                        .size(13)
                        .color(p.text),
                    space().width(Length::Fill),
                    chip_btn("Confirm", true, p, Message::ConfirmDeleteTrack(tid)),
                    ghost_btn("Cancel", p, Message::CancelConfirmDeleteTrack),
                ]
                .spacing(8)
                .align_y(Vertical::Center),
            )
            .padding([8, 12])
            .style(move |_| card_style_alt(p)),
        );
    }
    if app.tracks.is_empty() {
        col = col.push(text(s.empty_library).font(BODY_FONT).size(14).color(p.muted));
    } else if app.library_grid {
        let per_row = if win_width >= 1150.0 { 4 } else { 3 };
        let queue_list = app.tracks.clone();
        for chunk in app.tracks.chunks(per_row) {
            let mut r = row![].spacing(12);
            for t in chunk {
                let idx = queue_list
                    .iter()
                    .position(|x| x.id == t.id)
                    .unwrap_or(0);
                r = r.push(render_home_card(app, t, queue_list.clone(), idx, p));
            }
            col = col.push(r);
        }
    } else {
        let queue_list = app.tracks.clone();
        for (idx, t) in app.tracks.iter().enumerate() {
            col = col.push(render_track_row(app, t, queue_list.clone(), idx, p));
        }
    }
    if !app.stats_top_artists.is_empty() {
        col = col.push(text(s.top_artists).font(DISPLAY_FONT).size(17).color(p.text));
        let mut arow = row![].spacing(8);
        for (artist, ms, plays) in app.stats_top_artists.iter().take(4) {
            arow = arow.push(
                container(
                    column![
                        text(truncate_chars(artist, 18)).font(BODY_FONT).size(13).color(p.text),
                        text(format!("{plays}× · {}", format_duration_ms(*ms)))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.muted),
                    ]
                    .spacing(2),
                )
                .padding([10, 12])
                .style(move |_| card_style(p)),
            );
        }
        col = col.push(arow);
    }

    col.into()
}

fn render_playlists<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let mut col = column![text(s.playlists).font(DISPLAY_FONT).size(26).color(p.text)].spacing(14);

    if let Some(pid) = app.active_playlist_id {
        col = col.push(
            row![
                icon_btn(icons::BACK_SVG, 16.0, p.text, p, Message::OpenPlaylist(None)),
                styled_input(
                    "Playlist name",
                    &app.playlist_rename_input,
                    p,
                    Message::PlaylistRenameInput,
                    Message::RenameActivePlaylist
                ),
                ghost_btn(s.rename, p, Message::RenameActivePlaylist),
                icon_btn(
                    icons::TRASH_SVG,
                    16.0,
                    p.muted,
                    p,
                    Message::DeletePlaylist(pid)
                ),
            ]
            .spacing(8)
            .align_y(Vertical::Center),
        );

        let mut top_bar = row![
            accent_btn(
                s.play_all,
                p,
                Message::PlayPlaylistEntry {
                    index: 0,
                    shuffle: false
                }
            ),
            ghost_btn(
                s.shuffle,
                p,
                Message::PlayPlaylistEntry {
                    index: 0,
                    shuffle: true
                }
            ),
            ghost_btn(s.download_all, p, Message::DownloadPlaylistAll),
            ghost_btn(
                if app.pinned_playlist_ids.contains(&pid) {
                    s.unpin
                } else {
                    s.pin
                },
                p,
                Message::TogglePinPlaylist(pid)
            ),
        ]
        .spacing(8);
        if app.last_removed_playlist.is_some() {
            top_bar = top_bar.push(chip_btn("Undo", true, p, Message::UndoPlaylistRemove));
        }
        col = col.push(top_bar);

        if app.confirm_delete_playlist == Some(pid) {
            col = col.push(
                container(
                    row![
                        text("Delete this playlist?").font(BODY_FONT).size(13).color(p.text),
                        space().width(Length::Fill),
                        chip_btn("Confirm", true, p, Message::ConfirmDeletePlaylist(pid)),
                        ghost_btn("Cancel", p, Message::CancelConfirmDelete),
                    ]
                    .spacing(8)
                    .align_y(Vertical::Center),
                )
                .padding([8, 12])
                .style(move |_| card_style_alt(p)),
            );
        }

        let len = app.playlist_entries.len();
        if len == 0 {
            col = col.push(text(s.empty_library).font(BODY_FONT).size(14).color(p.muted));
        } else {
            for (idx, entry) in app.playlist_entries.iter().enumerate() {
                let tid = entry.track.id.clone();
                let dec = entry.repeat_count.saturating_sub(1).max(1);
                let inc = (entry.repeat_count + 1).min(20);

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
                .spacing(2)
                .align_y(Vertical::Center);

                if idx > 0 {
                    controls = controls.push(icon_btn(
                        icons::UP_SVG,
                        14.0,
                        p.muted,
                        p,
                        Message::MovePlaylistItem(pid, idx, idx - 1),
                    ));
                }
                if idx + 1 < len {
                    controls = controls.push(icon_btn(
                        icons::DOWN_SVG,
                        14.0,
                        p.muted,
                        p,
                        Message::MovePlaylistItem(pid, idx, idx + 1),
                    ));
                }
                controls = controls.push(icon_btn(
                    icons::CLOSE_SVG,
                    14.0,
                    p.muted,
                    p,
                    Message::RemoveFromPlaylist(pid, tid),
                ));

                let row_card = container(
                    row![
                        render_artwork(app, entry.track.artwork_uri.as_deref(), 44.0, 6.0, p),
                        button(
                            column![
                                text(truncate_chars(&entry.track.title, 42))
                                    .font(BODY_FONT)
                                    .size(14)
                                    .color(p.text),
                                text(truncate_chars(&entry.track.artist, 36))
                                    .font(BODY_FONT)
                                    .size(12)
                                    .color(p.muted),
                            ]
                            .spacing(2)
                        )
                        .width(Length::Fill)
                        .style(transparent_btn)
                        .on_press(Message::PlayPlaylistEntry {
                            index: idx,
                            shuffle: false
                        }),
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
        styled_input(
            s.new_playlist,
            &app.playlist_name_input,
            p,
            Message::PlaylistNameInput,
            Message::CreatePlaylist
        ),
        accent_btn(s.create, p, Message::CreatePlaylist),
    ]
    .spacing(10);
    col = col.push(create_row);

    for pl in &app.playlists {
        let pinned = app.pinned_playlist_ids.contains(&pl.id);
        col = col.push(
            button(
                row![
                    render_playlist_cover(app, &pl.artworks, 48.0, 8.0, p),
                    text(if pinned {
                        format!("★ {}", pl.name)
                    } else {
                        pl.name.clone()
                    })
                    .font(BODY_FONT)
                    .size(15)
                    .color(p.text),
                    space().width(Length::Fill),
                    text(format!("{} tracks", pl.track_count))
                        .font(MONO_FONT)
                        .size(12)
                        .color(p.muted),
                ]
                .spacing(12)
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

    if !app.stats_top_artists.is_empty() {
        col = col.push(text(s.top_artists).font(DISPLAY_FONT).size(17).color(p.text));
        let mut arow = row![].spacing(8);
        for (artist, ms, plays) in app.stats_top_artists.iter().take(4) {
            arow = arow.push(
                container(
                    column![
                        text(truncate_chars(artist, 18)).font(BODY_FONT).size(13).color(p.text),
                        text(format!("{plays}× · {}", format_duration_ms(*ms)))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.muted),
                    ]
                    .spacing(2),
                )
                .padding([10, 12])
                .style(move |_| card_style(p)),
            );
        }
        col = col.push(arow);
    }

    col.into()
}

fn render_now_playing<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    win_width: f32,
) -> Element<'a, Message> {
    let Some(track) = app.queue.current() else {
        return column![
            ghost_btn("← Back", p, Message::CloseNowPlaying),
            text(s.empty_queue).color(p.muted),
        ]
        .spacing(12)
        .into();
    };

    let art_size = if win_width >= 1050.0 { 260.0 } else { 200.0 };
    let engine_badge = app
        .active_stream_client
        .as_deref()
        .unwrap_or(track.source.label());

    let left_col = column![
        render_artwork(app, track.artwork_uri.as_deref(), art_size, 14.0, p),
        text(&track.title).font(DISPLAY_FONT).size(22).color(p.text),
        text(format!("{} · {}", track.artist, engine_badge))
            .font(BODY_FONT)
            .size(14)
            .color(p.muted),
        row![
            icon_btn(
                if track.is_liked {
                    icons::HEART_FILLED_SVG
                } else {
                    icons::HEART_SVG
                },
                20.0,
                if track.is_liked { p.accent } else { p.muted },
                p,
                Message::ToggleLike(track.clone())
            ),
            icon_btn(
                icons::LIST_PLUS_SVG,
                20.0,
                p.muted,
                p,
                Message::OpenPlaylistPicker(Some(track.clone()))
            ),
            ghost_btn(
                leak_speed_label(app.speed),
                p,
                Message::CycleSpeed
            ),
            button(
                row![
                    icons::tinted(
                        icons::SLEEP_SVG,
                        14.0,
                        if app.sleep_remaining_sec.is_some() || app.sleep_end_of_track {
                            p.accent
                        } else {
                            p.muted
                        }
                    ),
                    text(sleep_label(app.sleep_remaining_sec, app.sleep_end_of_track))
                        .font(MONO_FONT)
                        .size(11)
                        .color(if app.sleep_remaining_sec.is_some() || app.sleep_end_of_track {
                            p.accent
                        } else {
                            p.muted
                        }),
                ]
                .spacing(4)
                .align_y(Vertical::Center),
            )
            .padding([6, 8])
            .style(move |_t, st| ghost_style(p, st))
            .on_press(Message::CycleSleepTimer),
        ]
        .spacing(8)
        .align_y(Vertical::Center),
    ]
    .spacing(12)
    .align_x(Horizontal::Center)
    .width(if win_width >= 1000.0 {
        Length::Fixed(310.0)
    } else {
        Length::Fill
    });

    let mut lyrics_col = column![
        row![
            text(s.lyrics).font(DISPLAY_FONT).size(16).color(p.text),
            space().width(Length::Fill),
            ghost_btn("Share Card", p, Message::ExportLyricCard),
        ]
        .align_y(Vertical::Center),
    ]
    .spacing(8);
    if app.lyrics_loading {
        lyrics_col = lyrics_col.push(text("Loading lyrics...").font(BODY_FONT).size(13).color(p.muted));
    } else if app.lyrics_lines.is_empty() {
        lyrics_col = lyrics_col.push(text(s.no_lyrics).font(BODY_FONT).size(13).color(p.muted));
    } else {
        let active_idx = app.active_lyric_index();
        for (idx, line) in app.lyrics_lines.iter().enumerate() {
            let is_active = active_idx == Some(idx);
            let t = text(&line.text)
                .font(if is_active { DISPLAY_FONT } else { BODY_FONT })
                .size(if is_active { 18 } else { 15 })
                .color(if is_active { p.accent } else { p.muted });
            if let Some(ts) = line.time_ms {
                lyrics_col = lyrics_col.push(
                    button(t)
                        .width(Length::Fill)
                        .style(transparent_btn)
                        .on_press(Message::SeekToMs(ts)),
                );
            } else {
                lyrics_col = lyrics_col.push(t);
            }
        }
    }

    let lyrics_card = container(lyrics_col)
        .padding(18)
        .width(Length::Fill)
        .style(move |_| card_style(p));

    let body: Element<'a, Message> = if win_width >= 1000.0 {
        row![left_col, lyrics_card].spacing(24).into()
    } else {
        column![left_col, lyrics_card].spacing(20).into()
    };

    column![
        row![
            icon_btn(icons::BACK_SVG, 18.0, p.text, p, Message::CloseNowPlaying),
            text(s.now_playing).font(DISPLAY_FONT).size(20).color(p.text),
        ]
        .spacing(8)
        .align_y(Vertical::Center),
        body,
    ]
    .spacing(16)
    .into()
}

fn render_stats<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let period_chips = row![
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

    let source_chips = row![
        chip_btn(
            s.all,
            app.stats_source == StatsSourceFilter::All,
            p,
            Message::SetStatsSource(StatsSourceFilter::All)
        ),
        chip_btn(
            "YouTube",
            app.stats_source == StatsSourceFilter::YouTube,
            p,
            Message::SetStatsSource(StatsSourceFilter::YouTube)
        ),
        chip_btn(
            s.local,
            app.stats_source == StatsSourceFilter::Local,
            p,
            Message::SetStatsSource(StatsSourceFilter::Local)
        ),
    ]
    .spacing(8);

    let mins = app.stats_total_ms / 60_000;
    let total_card = container(
        row![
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
            space().width(Length::Fill),
            column![
                text(format!("{}", app.stats_streak_days))
                    .font(MONO_FONT)
                    .size(26)
                    .color(p.text),
                text(s.streak_days).font(BODY_FONT).size(12).color(p.muted),
            ]
            .align_x(Horizontal::Right)
            .spacing(2),
        ]
        .align_y(Vertical::Center),
    )
    .padding(20)
    .width(Length::Fill)
    .style(move |_| card_style(p));

    let mut col = column![
        text(s.stats).font(DISPLAY_FONT).size(26).color(p.text),
        period_chips,
        source_chips,
        row![
            accent_btn(
                if app.card_preview_open {
                    "Close Preview"
                } else {
                    "Share Card"
                },
                p,
                Message::ToggleCardPreview
            ),
            ghost_btn(
                "9:16",
                p,
                Message::ExportWrappedCard(crate::share_card::CardFormat::Story9x16)
            ),
            ghost_btn(
                "4:5",
                p,
                Message::ExportWrappedCard(crate::share_card::CardFormat::Portrait4x5)
            ),
            ghost_btn(
                "1:1",
                p,
                Message::ExportWrappedCard(crate::share_card::CardFormat::Square1x1)
            ),
        ]
        .spacing(8),
        total_card
    ]
    .spacing(12);

    if app.card_preview_open {
        let preview_controls = column![
            row![
                chip_btn(
                    "9:16",
                    app.card_format == crate::share_card::CardFormat::Story9x16,
                    p,
                    Message::SetCardFormat(crate::share_card::CardFormat::Story9x16)
                ),
                chip_btn(
                    "4:5",
                    app.card_format == crate::share_card::CardFormat::Portrait4x5,
                    p,
                    Message::SetCardFormat(crate::share_card::CardFormat::Portrait4x5)
                ),
                chip_btn(
                    "1:1",
                    app.card_format == crate::share_card::CardFormat::Square1x1,
                    p,
                    Message::SetCardFormat(crate::share_card::CardFormat::Square1x1)
                ),
                chip_btn(
                    if app.card_top_n == 5 { "Top 5" } else { "Top 3" },
                    false,
                    p,
                    Message::ToggleCardTopN
                ),
            ]
            .spacing(6),
            row![
                chip_btn(
                    app.card_backdrop.label(),
                    false,
                    p,
                    Message::CycleCardBackdrop
                ),
                chip_btn("User ID", app.card_show_id, p, Message::ToggleCardShowId),
                chip_btn(
                    "Data Usage",
                    app.card_show_data,
                    p,
                    Message::ToggleCardShowData
                ),
            ]
            .spacing(6),
            row![
                accent_btn("Save PNG", p, Message::SaveWrappedPreview),
                ghost_btn("Close", p, Message::ToggleCardPreview),
            ]
            .spacing(8),
        ]
        .spacing(10);

        let mut preview_row = row![preview_controls].spacing(18).align_y(Vertical::Center);
        if let Some(handle) = app.card_preview_handle.clone() {
            preview_row = preview_row.push(
                container(
                    iced_image::Image::new(handle)
                        .width(Length::Fixed(210.0))
                        .border_radius(10.0),
                )
                .padding(4)
                .style(move |_| card_style_alt(p)),
            );
        }
        col = col.push(
            container(preview_row)
                .padding(16)
                .width(Length::Fill)
                .style(move |_| card_style(p)),
        );
    }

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
                        text(truncate_chars(&item.title, 38))
                            .font(BODY_FONT)
                            .size(14)
                            .color(p.text),
                        text(truncate_chars(&item.artist, 32))
                            .font(BODY_FONT)
                            .size(12)
                            .color(p.muted),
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

    if !app.stats_top_artists.is_empty() {
        col = col.push(text(s.top_artists).font(DISPLAY_FONT).size(17).color(p.text));
        let mut arow = row![].spacing(8);
        for (artist, ms, plays) in app.stats_top_artists.iter().take(4) {
            arow = arow.push(
                container(
                    column![
                        text(truncate_chars(artist, 18)).font(BODY_FONT).size(13).color(p.text),
                        text(format!("{plays}× · {}", format_duration_ms(*ms)))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.muted),
                    ]
                    .spacing(2),
                )
                .padding([10, 12])
                .style(move |_| card_style(p)),
            );
        }
        col = col.push(arow);
    }

    col.into()
}

fn render_settings<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let cache_mb = (app.cache_bytes as f64) / (1024.0 * 1024.0);
    let dl_mb = (app.downloads_bytes as f64) / (1024.0 * 1024.0);
    let general = container(
        column![
            setting_row(
                s.profile_name,
                row![
                    render_artwork(app, app.profile_avatar_uri.as_deref(), 32.0, 16.0, p),
                    ghost_btn("Avatar", p, Message::PickProfileAvatar),
                    text_input("Sonora User", &app.profile_name)
                        .on_input(Message::ProfileNameInput)
                        .padding([6, 12])
                        .size(13)
                        .width(150),
                ]
                .spacing(8)
                .align_y(Vertical::Center)
                .into(),
                p
            ),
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
                "Stats timezone",
                ghost_btn(app.timezone_label(), p, Message::CycleTimezone),
                p
            ),
            setting_row(
                s.audio_quality,
                ghost_btn(app.quality.label(), p, Message::CycleQuality),
                p
            ),
            setting_row(
                s.autoplay_radio,
                chip_btn(
                    if app.autoplay_enabled { "On" } else { "Off" },
                    app.autoplay_enabled,
                    p,
                    Message::ToggleAutoplay
                ),
                p
            ),
            setting_row(
                s.offline_mode,
                chip_btn(
                    if app.offline_mode { "On" } else { "Off" },
                    app.offline_mode,
                    p,
                    Message::ToggleOfflineMode
                ),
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
                "Offline downloads",
                row![
                    text(format!("{dl_mb:.1} MB"))
                        .font(MONO_FONT)
                        .size(13)
                        .color(p.muted),
                    ghost_btn("Clear", p, Message::ClearDownloads),
                ]
                .spacing(10)
                .align_y(Vertical::Center)
                .into(),
                p
            ),
            setting_row(
                s.data_usage,
                row![
                    text(format!("{:.1} MB", (app.data_usage_bytes as f64) / (1024.0 * 1024.0)))
                        .font(MONO_FONT)
                        .size(13)
                        .color(p.muted),
                    ghost_btn("Reset", p, Message::ResetDataUsage),
                ]
                .spacing(10)
                .align_y(Vertical::Center)
                .into(),
                p
            ),
            setting_row(
                s.user_id,
                text(format!("{} · {}", app.user_hash_id, app.user_number_id))
                    .font(MONO_FONT)
                    .size(12)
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
        row![
            icons::tinted(icons::FOLDER_SVG, 18.0, p.accent),
            text(s.local_folders)
                .font(DISPLAY_FONT)
                .size(16)
                .color(p.text),
            space().width(Length::Fill),
            ghost_btn(s.scan_music, p, Message::AddDefaultMusicFolder),
        ]
        .spacing(8)
        .align_y(Vertical::Center),
        row![
            styled_input(
                "/path/to/music",
                &app.folder_input,
                p,
                Message::FolderInput,
                Message::AddFolder
            ),
            ghost_btn("Browse…", p, Message::BrowseFolder),
            accent_btn(s.add_folder, p, Message::AddFolder),
            ghost_btn(s.rescan, p, Message::RescanFolders),
        ]
        .spacing(8),
        setting_row(
            "Skip tracks shorter than",
            ghost_btn(
                if app.min_duration_sec == 0 {
                    "Off"
                } else if app.min_duration_sec == 30 {
                    "30s"
                } else if app.min_duration_sec == 60 {
                    "60s"
                } else {
                    "120s"
                },
                p,
                Message::CycleMinDurationSec
            ),
            p
        ),
        setting_row(
            "Skip files smaller than",
            ghost_btn(
                if app.min_size_kb == 0 {
                    "Off"
                } else if app.min_size_kb == 50 {
                    "50 KB"
                } else if app.min_size_kb == 100 {
                    "100 KB"
                } else if app.min_size_kb == 250 {
                    "250 KB"
                } else {
                    "500 KB"
                },
                p,
                Message::CycleMinSizeKb
            ),
            p
        ),
        row![
            styled_input(
                "Exclude folder keyword (e.g. Ringtones)",
                &app.exclude_input,
                p,
                Message::ExcludeInput,
                Message::AddExcludedFolder
            ),
            ghost_btn("Exclude", p, Message::AddExcludedFolder),
        ]
        .spacing(8),
    ]
    .spacing(10);

    for (idx, ex) in app.excluded_folders.iter().enumerate() {
        folders_col = folders_col.push(
            row![
                text(format!("✕ {ex}")).font(MONO_FONT).size(11).color(p.warn),
                space().width(Length::Fill),
                icon_btn(
                    icons::CLOSE_SVG,
                    12.0,
                    p.muted,
                    p,
                    Message::RemoveExcludedFolder(idx)
                ),
            ]
            .align_y(Vertical::Center),
        );
    }

    for (idx, f) in app.local_folders.iter().enumerate() {
        folders_col = folders_col.push(
            row![
                text(f).font(MONO_FONT).size(12).color(p.muted),
                space().width(Length::Fill),
                icon_btn(
                    icons::CLOSE_SVG,
                    14.0,
                    p.muted,
                    p,
                    Message::RemoveFolder(idx)
                ),
            ]
            .align_y(Vertical::Center),
        );
    }

    let folders_card = container(folders_col)
        .padding(18)
        .width(Length::Fill)
        .style(move |_| card_style(p));

    let mut about_col = column![
        row![
            icons::logo_mark(28.0),
            text(s.about).font(DISPLAY_FONT).size(16).color(p.text),
        ]
        .spacing(10)
        .align_y(Vertical::Center),
        text("Sonora Desktop v0.0.22 · Apache-2.0 · Rust + iced 0.14")
            .font(BODY_FONT)
            .size(13)
            .color(p.muted),
        text("YouTube engine: VISIONOS 1.02 (mediora v0.6.4 parity) · LRCLIB + MPLYt_")
            .font(MONO_FONT)
            .size(11)
            .color(p.muted),
        row![
            accent_btn("Check updates", p, Message::CheckUpdates),
            ghost_btn("Releases", p, Message::OpenUrl(crate::app::RELEASES_URL)),
            ghost_btn("License", p, Message::OpenUrl(crate::app::LICENSE_URL)),
            ghost_btn("Website", p, Message::OpenUrl(crate::app::WEBSITE_URL)),
            ghost_btn("GitHub", p, Message::OpenUrl(crate::app::GITHUB_URL)),
        ]
        .spacing(6),
        row![
            ghost_btn("Report a bug", p, Message::OpenUrl(crate::app::BUG_REPORT_URL)),
            ghost_btn(
                "Request a feature",
                p,
                Message::OpenUrl(crate::app::FEATURE_REQUEST_URL)
            ),
            ghost_btn("Saweria", p, Message::OpenUrl(crate::app::SAWERIA_URL)),
            ghost_btn("SociaBuzz", p, Message::OpenUrl(crate::app::SOCIABUZZ_URL)),
        ]
        .spacing(6),
        text(s.sync_soon).font(BODY_FONT).size(13).color(p.accent),
    ]
    .spacing(8);

    if let Some(upd) = app.update_status.as_deref() {
        about_col = about_col.push(text(upd).font(MONO_FONT).size(12).color(p.accent));
    }

    let about_card = container(about_col)
        .padding(18)
        .width(Length::Fill)
        .style(move |_| card_style(p));

    let mut eq_preset_row = row![].spacing(6);
    for preset in EqPreset::ALL {
        eq_preset_row = eq_preset_row.push(chip_btn(
            preset.label(),
            app.eq.preset == preset,
            p,
            Message::SelectEqPreset(preset),
        ));
    }
    let mut eq_bands_col = column![].spacing(6);
    for i in 0..5 {
        let db = app.eq.bands_db[i];
        eq_bands_col = eq_bands_col.push(
            row![
                text(EQ_LABELS[i])
                    .font(MONO_FONT)
                    .size(11)
                    .color(p.muted)
                    .width(56),
                slider(-12.0..=12.0, db, move |v| Message::SetEqBand(i, v))
                    .step(0.5_f32)
                    .width(Length::Fill),
                text(format!("{:+.1} dB", db))
                    .font(MONO_FONT)
                    .size(11)
                    .color(if app.eq.enabled { p.accent } else { p.muted })
                    .width(62),
            ]
            .spacing(10)
            .align_y(Vertical::Center),
        );
    }
    let eq_card = container(
        column![
            row![
                icons::tinted(icons::EQ_SVG, 18.0, p.accent),
                text(s.equalizer)
                    .font(DISPLAY_FONT)
                    .size(16)
                    .color(p.text),
                space().width(Length::Fill),
                chip_btn(
                    if app.eq.enabled { "On" } else { "Off" },
                    app.eq.enabled,
                    p,
                    Message::ToggleEqEnabled
                ),
            ]
            .spacing(8)
            .align_y(Vertical::Center),
            eq_preset_row,
            eq_bands_col,
        ]
        .spacing(10),
    )
    .padding(18)
    .width(Length::Fill)
    .style(move |_| card_style(p));

    let backup_card = container(
        column![
            text(s.backup)
                .font(DISPLAY_FONT)
                .size(16)
                .color(p.text),
            text("Compatible with Android .sonora backups (PBKDF2 210k + AES-256-GCM).")
                .font(BODY_FONT)
                .size(12)
                .color(p.muted),
            styled_input(
                "/path/to/sonora-backup.sonora",
                &app.backup_path,
                p,
                Message::BackupPathInput,
                Message::ExportBackup
            ),
            text_input("Passphrase (min 6 chars)", &app.backup_passphrase)
                .secure(true)
                .on_input(Message::BackupPassphraseInput)
                .padding([9, 14])
                .size(13),
            row![
                accent_btn("Export Backup", p, Message::ExportBackup),
                ghost_btn("Restore Backup", p, Message::ImportBackup),
            ]
            .spacing(10),
        ]
        .spacing(10),
    )
    .padding(18)
    .width(Length::Fill)
    .style(move |_| card_style(p));

    column![
        text(s.settings).font(DISPLAY_FONT).size(26).color(p.text),
        general,
        eq_card,
        backup_card,
        folders_card,
        about_card
    ]
    .spacing(14)
    .into()
}

fn render_right_panel<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let tabs = row![
        chip_btn(
            s.queue,
            app.right_panel == RightPanel::Queue,
            p,
            Message::TogglePanel(RightPanel::Queue)
        ),
        chip_btn(
            s.lyrics,
            app.right_panel == RightPanel::Lyrics,
            p,
            Message::TogglePanel(RightPanel::Lyrics)
        ),
        space().width(Length::Fill),
        icon_btn(
            icons::CLOSE_SVG,
            14.0,
            p.muted,
            p,
            Message::TogglePanel(RightPanel::None)
        ),
    ]
    .spacing(6)
    .align_y(Vertical::Center);

    let mut content = column![].spacing(8);
    if app.right_panel == RightPanel::Queue {
        if app.queue.items.is_empty() {
            content = content.push(text(s.empty_queue).font(BODY_FONT).size(13).color(p.muted));
        } else {
            let mut action_bar = row![ghost_btn("Clear", p, Message::ClearQueue)].spacing(6);
            if app.last_removed_queue.is_some() {
                action_bar = action_bar.push(chip_btn("Undo", true, p, Message::UndoQueueRemove));
            }
            content = content.push(action_bar);
            let qlen = app.queue.items.len();
            for (idx, t) in app.queue.items.iter().enumerate() {
                let is_cur = app.queue.current_index == Some(idx);
                let target_rep = app.queue.repeat_targets.get(idx).copied().unwrap_or(1);
                let mut row_el = row![
                    button(
                        column![
                            text(truncate_chars(&t.title, 22))
                                .font(BODY_FONT)
                                .size(13)
                                .color(if is_cur { p.accent } else { p.text }),
                            text(truncate_chars(&t.artist, 20))
                                .font(BODY_FONT)
                                .size(11)
                                .color(p.muted),
                        ]
                        .spacing(2)
                    )
                    .width(Length::Fill)
                    .style(transparent_btn)
                    .on_press(Message::JumpToQueueIndex(idx)),
                ]
                .spacing(2)
                .align_y(Vertical::Center);

                if target_rep > 1 {
                    row_el = row_el.push(
                        text(format!("{target_rep}×"))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.accent),
                    );
                }
                if idx > 0 {
                    row_el = row_el.push(icon_btn(
                        icons::UP_SVG,
                        12.0,
                        p.muted,
                        p,
                        Message::MoveQueueItem(idx, idx - 1),
                    ));
                }
                if idx + 1 < qlen {
                    row_el = row_el.push(icon_btn(
                        icons::DOWN_SVG,
                        12.0,
                        p.muted,
                        p,
                        Message::MoveQueueItem(idx, idx + 1),
                    ));
                }
                row_el = row_el.push(icon_btn(
                    icons::CLOSE_SVG,
                    12.0,
                    p.muted,
                    p,
                    Message::RemoveFromQueue(idx),
                ));
                content = content.push(row_el);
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
                .size(if is_active { 16 } else { 13 })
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
        column![tabs, styled_scroll(content, p).height(Length::Fill)]
            .spacing(12)
            .padding(14),
    )
    .width(292)
    .height(Length::Fill)
    .style(move |_| container::Style {
        background: Some(Background::Color(p.surface)),
        ..Default::default()
    })
    .into()
}

fn render_player_bar<'a>(
    app: &'a SonoraApp,
    p: Palette,
    _s: &Strings,
    compact: bool,
) -> Element<'a, Message> {
    let cur = app.queue.current();
    let title = truncate_chars(
        cur.map(|t| t.title.as_str()).unwrap_or("Nothing playing"),
        if compact { 13 } else { 24 },
    );
    let artist = if app.is_loading_stream {
        "Loading...".to_string()
    } else {
        truncate_chars(
            cur.map(|t| t.artist.as_str()).unwrap_or("Sonora"),
            if compact { 13 } else { 22 },
        )
    };

    let mut left_row = row![
        button(
            row![
                render_artwork(app, cur.and_then(|t| t.artwork_uri.as_deref()), 48.0, 6.0, p),
                column![
                    text(title).font(BODY_FONT).size(13).color(p.text),
                    text(artist).font(BODY_FONT).size(11).color(p.muted),
                ]
                .spacing(2),
            ]
            .spacing(10)
            .align_y(Vertical::Center),
        )
        .style(transparent_btn)
        .on_press(Message::OpenNowPlaying),
    ]
    .spacing(6)
    .align_y(Vertical::Center);
    if !compact {
        if let Some(track) = cur {
            left_row = left_row.push(icon_btn(
                if track.is_liked {
                    icons::HEART_FILLED_SVG
                } else {
                    icons::HEART_SVG
                },
                16.0,
                if track.is_liked { p.accent } else { p.muted },
                p,
                Message::ToggleLike(track.clone()),
            ));
        }
    }
    let left = container(left_row).width(Length::Fixed(if compact { 170.0 } else { 248.0 }));

    let play_circle = button(
        container(icons::tinted(
            if app.is_playing {
                icons::PAUSE_SVG
            } else {
                icons::PLAY_SVG
            },
            18.0,
            p.accent_ink,
        ))
        .width(38)
        .height(38)
        .center_x(38)
        .center_y(38),
    )
    .width(38)
    .height(38)
    .padding(0)
    .style(move |_t, _st| button::Style {
        background: Some(Background::Color(p.accent)),
        text_color: p.accent_ink,
        border: Border {
            radius: 19.0.into(),
            ..Default::default()
        },
        ..Default::default()
    })
    .on_press(Message::TogglePlayPause);

    let mut transport = row![].spacing(4).align_y(Vertical::Center);
    if !compact {
        transport = transport.push(icon_btn(
            icons::SHUFFLE_SVG,
            16.0,
            if app.queue.shuffle { p.accent } else { p.muted },
            p,
            Message::ToggleShuffle,
        ));
    }
    transport = transport
        .push(icon_btn(icons::PREV_SVG, 18.0, p.text, p, Message::SkipPrevious))
        .push(play_circle)
        .push(icon_btn(icons::NEXT_SVG, 18.0, p.text, p, Message::SkipNext));
    if !compact {
        let rep_color = if app.queue.repeat_mode == RepeatMode::Off {
            p.muted
        } else {
            p.accent
        };
        transport = transport.push(icon_btn(
            icons::REPEAT_SVG,
            16.0,
            rep_color,
            p,
            Message::CycleRepeat,
        ));
        if app.queue.repeat_mode == RepeatMode::One {
            transport = transport.push(text("1").font(MONO_FONT).size(10).color(p.accent));
        }
    }

    let max_ms = app.duration_ms.max(1) as f32;
    let cur_ms = (app.position_ms as f32).min(max_ms);
    let seek_row = row![
        text(format_duration_ms(app.position_ms))
            .font(MONO_FONT)
            .size(11)
            .color(p.muted),
        slider(0.0..=max_ms, cur_ms, Message::Seek)
            .width(Length::Fill)
            .style(move |_t, st| thin_slider_style(p, st)),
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

    let mut right = row![
        icon_btn(
            icons::LYRICS_SVG,
            18.0,
            if app.right_panel == RightPanel::Lyrics || app.tab == NavTab::NowPlaying {
                p.accent
            } else {
                p.muted
            },
            p,
            if compact {
                Message::OpenNowPlaying
            } else {
                Message::TogglePanel(RightPanel::Lyrics)
            }
        ),
        icon_btn(
            icons::QUEUE_SVG,
            18.0,
            if app.right_panel == RightPanel::Queue {
                p.accent
            } else {
                p.muted
            },
            p,
            Message::TogglePanel(RightPanel::Queue)
        ),
        icon_btn(icons::EXPAND_SVG, 16.0, p.muted, p, Message::OpenNowPlaying),
    ]
    .spacing(4)
    .align_y(Vertical::Center);

    if !compact {
        right = right
            .push(tip(
                icon_btn(
                    icons::EQ_SVG,
                    16.0,
                    if app.eq.enabled { p.accent } else { p.muted },
                    p,
                    Message::Navigate(NavTab::Settings),
                ),
                "Equalizer",
                p,
                tooltip::Position::Top,
            ))
            .push(icons::tinted(icons::VOLUME_SVG, 16.0, p.muted))
            .push(
                slider(0.0..=1.0, app.volume, Message::VolumeChanged)
                    .width(78)
                    .style(move |_t, st| thin_slider_style(p, st)),
            );
    }

    container(
        row![left, center, right]
            .spacing(12)
            .align_y(Vertical::Center),
    )
    .width(Length::Fill)
    .padding([10, 14])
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

    let mut actions = row![
        icon_btn(
            if track.is_liked {
                icons::HEART_FILLED_SVG
            } else {
                icons::HEART_SVG
            },
            16.0,
            if track.is_liked { p.accent } else { p.muted },
            p,
            Message::ToggleLike(track.clone())
        ),
        icon_btn(
            icons::NEXT_SVG,
            13.0,
            p.muted,
            p,
            Message::PlayNext(track.clone())
        ),
        icon_btn(
            icons::PLUS_SVG,
            15.0,
            p.muted,
            p,
            Message::AddToQueue(track.clone())
        ),
        icon_btn(
            icons::LIST_PLUS_SVG,
            16.0,
            p.muted,
            p,
            Message::OpenPlaylistPicker(Some(track.clone()))
        ),
    ]
    .spacing(2)
    .align_y(Vertical::Center);

    if track.source == crate::domain::models::TrackSource::YouTube {
        let dl_color = if app.downloading_ids.contains(&track.id) {
            p.accent
        } else {
            p.muted
        };
        actions = actions.push(icon_btn(
            icons::DOWNLOAD_SVG,
            15.0,
            dl_color,
            p,
            Message::DownloadTrackOffline(track.clone()),
        ));
    }

    if app.tab == NavTab::Library {
        if app.library_filter == LibraryFilter::Downloads {
            actions = actions.push(icon_btn(
                icons::TRASH_SVG,
                15.0,
                p.warn,
                p,
                Message::RemoveSingleDownload(track.id.clone()),
            ));
        } else {
            actions = actions
                .push(icon_btn(
                    icons::EDIT_SVG,
                    14.0,
                    p.muted,
                    p,
                    Message::OpenEditTrack(Some(track.clone())),
                ))
                .push(icon_btn(
                    icons::TRASH_SVG,
                    15.0,
                    p.muted,
                    p,
                    Message::DeleteLibraryTrack(track.id.clone()),
                ));
        }
    }

    let mut row_items = row![].spacing(10).align_y(Vertical::Center);
    if app.tab == NavTab::Library && app.select_mode {
        let checked = app.selected_track_ids.contains(&track.id);
        row_items = row_items.push(chip_btn(
            if checked { "✓" } else { " " },
            checked,
            p,
            Message::ToggleSelectTrack(track.id.clone()),
        ));
    }
    row_items = row_items.push(render_artwork(app, track.artwork_uri.as_deref(), 44.0, 6.0, p));
    if is_active && app.is_playing {
        row_items = row_items.push(eq_bars(app.eq_anim_phase, p.accent));
    }
    row_items = row_items
        .push(
            button(
                column![
                    text(truncate_chars(&track.title, 44))
                        .font(BODY_FONT)
                        .size(14)
                        .color(if is_active { p.accent } else { p.text }),
                    text(format!(
                        "{} · {}",
                        truncate_chars(&track.artist, 28),
                        track.source.label()
                    ))
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.muted),
                ]
                .spacing(2),
            )
            .width(Length::Fill)
            .style(transparent_btn)
            .on_press(play_msg),
        )
        .push(
            text(format_duration_ms(track.duration_ms))
                .font(MONO_FONT)
                .size(12)
                .color(p.muted),
        )
        .push(actions);

    container(row_items)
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

fn render_edit_track_card<'a>(app: &'a SonoraApp, p: Palette) -> Element<'a, Message> {
    container(
        column![
            row![
                text("Edit track info").font(DISPLAY_FONT).size(14).color(p.text),
                space().width(Length::Fill),
                icon_btn(icons::CLOSE_SVG, 14.0, p.muted, p, Message::OpenEditTrack(None)),
            ]
            .align_y(Vertical::Center),
            styled_input("Title", &app.edit_title, p, Message::EditTitleInput, Message::SaveEditTrack),
            styled_input("Artist", &app.edit_artist, p, Message::EditArtistInput, Message::SaveEditTrack),
            styled_input("Album (optional)", &app.edit_album, p, Message::EditAlbumInput, Message::SaveEditTrack),
            row![
                accent_btn("Save", p, Message::SaveEditTrack),
                ghost_btn("Pick cover…", p, Message::PickTrackCover),
                ghost_btn("Cancel", p, Message::OpenEditTrack(None)),
            ]
            .spacing(8),
        ]
        .spacing(8),
    )
    .padding(14)
    .width(Length::Fill)
    .style(move |_| container::Style {
        background: Some(Background::Color(p.surface)),
        border: Border {
            radius: 12.0.into(),
            color: p.accent,
            width: 1.0,
        },
        ..Default::default()
    })
    .into()
}

fn render_artist_detail<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let header = row![
        icon_btn(icons::BACK_SVG, 18.0, p.text, p, Message::CloseArtist),
        render_artwork(app, app.active_artist_avatar.as_deref(), 68.0, 34.0, p),
        column![
            text(&app.active_artist).font(DISPLAY_FONT).size(24).color(p.text),
            text(format!("{} tracks", app.artist_tracks.len()))
                .font(MONO_FONT)
                .size(12)
                .color(p.muted),
        ]
        .spacing(4),
        space().width(Length::Fill),
    ]
    .spacing(14)
    .align_y(Vertical::Center);

    let mut col = column![header].spacing(14);
    if !app.artist_tracks.is_empty() {
        let first = app.artist_tracks[0].clone();
        col = col.push(
            row![
                accent_btn(
                    s.play_all,
                    p,
                    Message::PlayTrack {
                        track: first,
                        queue: app.artist_tracks.clone(),
                        start_index: 0,
                        repeat_counts: Vec::new(),
                    }
                ),
                ghost_btn("Search more", p, Message::SearchArtist(app.active_artist.clone())),
            ]
            .spacing(10),
        );
    }
    if app.artist_loading && app.artist_tracks.is_empty() {
        col = col.push(text("Loading artist tracks...").font(BODY_FONT).size(13).color(p.muted));
    }
    let queue_list = app.artist_tracks.clone();
    for (idx, t) in app.artist_tracks.iter().enumerate() {
        col = col.push(render_track_row(app, t, queue_list.clone(), idx, p));
    }
    if !app.stats_top_artists.is_empty() {
        col = col.push(text(s.top_artists).font(DISPLAY_FONT).size(17).color(p.text));
        let mut arow = row![].spacing(8);
        for (artist, ms, plays) in app.stats_top_artists.iter().take(4) {
            arow = arow.push(
                container(
                    column![
                        text(truncate_chars(artist, 18)).font(BODY_FONT).size(13).color(p.text),
                        text(format!("{plays}× · {}", format_duration_ms(*ms)))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.muted),
                    ]
                    .spacing(2),
                )
                .padding([10, 12])
                .style(move |_| card_style(p)),
            );
        }
        col = col.push(arow);
    }

    col.into()
}

fn render_playlist_cover<'a>(
    app: &'a SonoraApp,
    artworks: &[String],
    size: f32,
    radius: f32,
    p: Palette,
) -> Element<'a, Message> {
    if artworks.len() >= 4 {
        let half = size / 2.0;
        return container(
            column![
                row![
                    render_artwork(app, Some(&artworks[0]), half, 2.0, p),
                    render_artwork(app, Some(&artworks[1]), half, 2.0, p),
                ],
                row![
                    render_artwork(app, Some(&artworks[2]), half, 2.0, p),
                    render_artwork(app, Some(&artworks[3]), half, 2.0, p),
                ],
            ],
        )
        .width(size)
        .height(size)
        .clip(true)
        .style(move |_| container::Style {
            border: Border {
                radius: radius.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .into();
    }
    if let Some(first) = artworks.first() {
        return render_artwork(app, Some(first), size, radius, p);
    }
    container(icons::tinted(icons::PLAYLIST_SVG, size * 0.45, p.accent))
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

fn render_artwork<'a>(
    app: &'a SonoraApp,
    uri: Option<&str>,
    size: f32,
    radius: f32,
    p: Palette,
) -> Element<'a, Message> {
    if let Some(handle) = uri.and_then(|u| app.artwork_cache.get(u)) {
        return iced_image::Image::new(handle.clone())
            .width(size)
            .height(size)
            .content_fit(iced::ContentFit::Cover)
            .border_radius(radius)
            .into();
    }

    container(icons::tinted(icons::MUSIC_NOTE_SVG, size * 0.42, p.muted))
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

fn styled_input<'a>(
    placeholder: &'a str,
    value: &'a str,
    p: Palette,
    on_input: fn(String) -> Message,
    on_submit: Message,
) -> Element<'a, Message> {
    text_input(placeholder, value)
        .on_input(on_input)
        .on_submit(on_submit)
        .padding([9, 14])
        .size(13)
        .style(move |_t, _st| text_input::Style {
            background: Background::Color(p.surface_alt),
            border: Border {
                radius: 18.0.into(),
                color: p.border,
                width: 1.0,
            },
            icon: p.muted,
            placeholder: p.muted,
            value: p.text,
            selection: p.accent,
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

fn card_style_alt(p: Palette) -> container::Style {
    container::Style {
        background: Some(Background::Color(p.surface_alt)),
        border: Border {
            radius: 8.0.into(),
            color: p.border,
            width: 1.0,
        },
        ..Default::default()
    }
}

fn ghost_style(p: Palette, status: button::Status) -> button::Style {
    button::Style {
        background: Some(Background::Color(if matches!(status, button::Status::Hovered) {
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
    }
}

fn transparent_btn(_theme: &Theme, _status: button::Status) -> button::Style {
    button::Style {
        background: None,
        ..Default::default()
    }
}

fn styled_scroll<'a>(content: impl Into<Element<'a, Message>>, p: Palette) -> scrollable::Scrollable<'a, Message> {
    scrollable(content)
        .direction(scrollable::Direction::Vertical(
            scrollable::Scrollbar::new().width(6).scroller_width(6),
        ))
        .spacing(4)
        .style(move |_t, st| {
            let hover = matches!(
                st,
                scrollable::Status::Hovered { .. } | scrollable::Status::Dragged { .. }
            );
            scrollable::Style {
                container: container::Style::default(),
                vertical_rail: scrollable::Rail {
                    background: None,
                    border: Border::default(),
                    scroller: scrollable::Scroller {
                        background: Background::Color(if hover { p.muted } else { p.border }),
                        border: Border {
                            radius: 3.0.into(),
                            ..Default::default()
                        },
                    },
                },
                horizontal_rail: scrollable::Rail {
                    background: None,
                    border: Border::default(),
                    scroller: scrollable::Scroller {
                        background: Background::Color(p.border),
                        border: Border::default(),
                    },
                },
                gap: None,
                auto_scroll: scrollable::AutoScroll {
                    background: Background::Color(p.surface_alt),
                    border: Border::default(),
                    shadow: iced::Shadow::default(),
                    icon: p.text,
                },
            }
        })
}

fn thin_slider_style(p: Palette, status: slider::Status) -> slider::Style {
    let active = matches!(status, slider::Status::Hovered | slider::Status::Dragged);
    slider::Style {
        rail: slider::Rail {
            backgrounds: (
                Background::Color(p.accent),
                Background::Color(p.surface_alt),
            ),
            width: 4.0,
            border: Border {
                radius: 2.0.into(),
                ..Default::default()
            },
        },
        handle: slider::Handle {
            shape: slider::HandleShape::Circle {
                radius: if active { 6.0 } else { 4.5 },
            },
            background: Background::Color(if active { p.text } else { p.accent }),
            border_width: 0.0,
            border_color: Color::TRANSPARENT,
        },
    }
}

fn tip<'a>(
    content: impl Into<Element<'a, Message>>,
    label: &'static str,
    p: Palette,
    position: tooltip::Position,
) -> Element<'a, Message> {
    tooltip(
        content,
        container(text(label).font(BODY_FONT).size(11).color(p.text))
            .padding([4, 8])
            .style(move |_| card_style_alt(p)),
        position,
    )
    .gap(6.0)
    .delay(Duration::from_millis(250))
    .into()
}

fn icon_btn(
    icon_bytes: &'static [u8],
    size: f32,
    color: Color,
    p: Palette,
    msg: Message,
) -> Element<'static, Message> {
    button(icons::tinted(icon_bytes, size, color))
        .padding([6, 6])
        .style(move |_t, st| ghost_style(p, st))
        .on_press(msg)
        .into()
}

fn ghost_btn<'a>(label: &'a str, p: Palette, msg: Message) -> Element<'a, Message> {
    button(text(label).font(BODY_FONT).size(12).color(p.muted))
        .padding([6, 10])
        .style(move |_t, st| ghost_style(p, st))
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

fn eq_bars<'a>(phase: u8, color: Color) -> Element<'a, Message> {
    let heights = [
        [6.0_f32, 13.0, 9.0, 15.0, 7.0],
        [12.0, 7.0, 15.0, 8.0, 11.0],
        [15.0, 11.0, 6.0, 12.0, 14.0],
        [8.0, 15.0, 12.0, 6.0, 9.0],
    ][(phase as usize) % 4];
    let mut r = row![].spacing(2).align_y(Vertical::Bottom).height(16);
    for h in heights {
        r = r.push(
            container(space().width(2.5).height(h))
                .style(move |_| container::Style {
                    background: Some(Background::Color(color)),
                    border: Border {
                        radius: 1.5.into(),
                        ..Default::default()
                    },
                    ..Default::default()
                }),
        );
    }
    r.into()
}

fn truncate_chars(s: &str, max: usize) -> String {
    if s.chars().count() <= max {
        s.to_string()
    } else {
        let mut out: String = s.chars().take(max.saturating_sub(1)).collect();
        out.push('…');
        out
    }
}

fn leak_speed_label(speed: f32) -> &'static str {
    if (speed - 0.75).abs() < 0.01 {
        "0.75×"
    } else if (speed - 1.25).abs() < 0.01 {
        "1.25×"
    } else if (speed - 1.5).abs() < 0.01 {
        "1.5×"
    } else if (speed - 2.0).abs() < 0.01 {
        "2.0×"
    } else {
        "1.0×"
    }
}

fn sleep_label(rem_sec: Option<u64>, end_of_track: bool) -> String {
    if end_of_track {
        "End".to_string()
    } else if let Some(s) = rem_sec {
        format!("{}m", (s + 59) / 60)
    } else {
        "Off".to_string()
    }
}
