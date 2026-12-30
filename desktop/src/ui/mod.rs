use crate::app::{
    LibraryFilter, Message, NavTab, QueueSource, RightPanel, SonoraApp, StatsSourceFilter,
    MAX_LIBRARY_VISIBLE_ROWS,
};
use crate::audio::eq::{EqPreset, EQ_LABELS};
use crate::domain::models::{
    format_duration_human, format_duration_ms, RepeatMode, StatsPeriod, Track, TrackSource,
};
use crate::icons;
use crate::share_card::CardFormat;
use crate::theme::{Palette, Strings, BODY_FONT, DISPLAY_FONT, DISPLAY_SEMIBOLD, MONO_FONT};
use iced::alignment::{Horizontal, Vertical};
use iced::widget::{
    button, column, container, image as iced_image, mouse_area, responsive, row, scrollable,
    slider, space, stack, text, text_input, tooltip,
};
use iced::{Background, Border, Color, Element, Length, Padding, Theme};
use std::time::Duration;

const APP_VERSION: &str = env!("CARGO_PKG_VERSION");

pub fn render_root(app: &SonoraApp) -> Element<'_, Message> {
    responsive(move |size| {
        let p = Palette::for_theme(app.theme);
        let s = Strings::for_lang(app.lang);

        let auto_compact = size.width < 920.0;
        let compact_sidebar = app.sidebar_collapsed.unwrap_or(auto_compact);
        let narrow_player = size.width < 960.0;
        let show_right = app.right_panel != RightPanel::None
            && app.tab != NavTab::NowPlaying
            && size.width >= 980.0;

        let sidebar_w = if compact_sidebar {
            64.0
        } else {
            app.sidebar_width.clamp(180.0, 360.0)
        };
        let right_w = if show_right { 300.0 } else { 0.0 };
        // Account for 16px outer padding + sidebar/handle/right gaps + 40px main pane padding
        let sidebar_gap = if compact_sidebar { 8.0 } else { 10.0 };
        let right_gap = if show_right && !compact_sidebar { 2.0 } else { 0.0 };
        let main_width = (size.width - sidebar_w - right_w - 16.0 - sidebar_gap - right_gap - 40.0).max(240.0);

        let sidebar = render_sidebar(app, p, &s, compact_sidebar);
        let main_area = render_main(app, p, &s, main_width, narrow_player);

        let mut body_row = row![sidebar].height(Length::Fill);
        if !compact_sidebar {
            let handle = mouse_area(
                container(space().width(6.0).height(Length::Fill)).style(move |_| {
                    container::Style {
                        background: Some(Background::Color(if app.is_resizing_sidebar {
                            p.accent
                        } else {
                            Color::TRANSPARENT
                        })),
                        border: Border {
                            radius: 3.0.into(),
                            ..Default::default()
                        },
                        ..Default::default()
                    }
                }),
            )
            .interaction(iced::mouse::Interaction::ResizingHorizontally)
            .on_press(Message::StartSidebarResize);
            body_row = body_row.push(handle).push(main_area).spacing(2);
        } else {
            body_row = body_row.push(space().width(8.0)).push(main_area);
        }
        if show_right {
            body_row = body_row.push(render_right_panel(app, p, &s));
        }

        let player_bar = render_player_bar(app, p, &s, narrow_player, size.width < 980.0);

        let shell: Element<'_, Message> = container(
            column![
                container(body_row)
                    .padding(Padding {
                        top: 8.0,
                        right: 8.0,
                        bottom: 8.0,
                        left: 8.0,
                    })
                    .height(Length::Fill),
                player_bar
            ]
            .height(Length::Fill),
        )
        .width(Length::Fill)
        .height(Length::Fill)
        .style(move |_| container::Style {
            background: Some(Background::Color(p.bg)),
            text_color: Some(p.text),
            ..Default::default()
        })
        .into();

        let mut layers: Vec<Element<'_, Message>> = vec![shell];

        // Single active modal overlay with backdrop scrim
        if let Some(modal) = render_active_modal(app, p, &s) {
            layers.push(
                mouse_area(
                    container(mouse_area(modal).on_press(Message::Noop))
                        .width(Length::Fill)
                        .height(Length::Fill)
                        .center_x(Length::Fill)
                        .center_y(Length::Fill)
                        .padding(24)
                        .style(|_| container::Style {
                            background: Some(Background::Color(Color {
                                r: 0.0,
                                g: 0.0,
                                b: 0.0,
                                a: 0.62,
                            })),
                            ..Default::default()
                        }),
                )
                .on_press(Message::CloseModals)
                .into(),
            );
        }

        // Floating toast anchored above player bar (stays visible above modal scrim)
        if let Some(status) = app.status_message.as_deref() {
            layers.push(
                container(
                    container(
                        row![
                            text(truncate_chars(status, 72))
                                .font(BODY_FONT)
                                .size(13)
                                .color(p.text),
                            icon_btn_tip(
                                icons::CLOSE_SVG,
                                13.0,
                                p.muted,
                                p,
                                s.close,
                                Message::DismissStatus,
                            ),
                        ]
                        .spacing(12)
                        .align_y(Vertical::Center),
                    )
                    .padding([8, 14])
                    .style(move |_| container::Style {
                        background: Some(Background::Color(p.surface_alt)),
                        border: Border {
                            radius: 10.0.into(),
                            color: p.border_strong,
                            width: 1.0,
                        },
                        ..Default::default()
                    }),
                )
                .width(Length::Fill)
                .height(Length::Fill)
                .align_x(Horizontal::Center)
                .align_y(Vertical::Bottom)
                .padding(Padding {
                    bottom: 88.0,
                    ..Padding::ZERO
                })
                .into(),
            );
        }

        stack(layers).into()
    })
    .into()
}

fn render_active_modal<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
) -> Option<Element<'a, Message>> {
    if app.show_whats_new {
        return Some(render_whats_new_modal(app, p, s));
    }
    if app.show_update_modal {
        return Some(render_update_modal(app, p, s));
    }
    if app.show_import_modal {
        return Some(render_import_modal(app, p, s));
    }
    if let Some(track) = app.menu_track.clone() {
        return Some(render_track_menu_modal(app, track, p, s));
    }
    if let Some(track) = app.picker_track.clone() {
        return Some(render_playlist_picker_modal(app, track, p, s));
    }
    if app.edit_track_id.is_some() {
        return Some(render_edit_track_modal(app, p, s));
    }
    if app.eq_modal_open {
        return Some(render_eq_modal(app, p, s));
    }
    None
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
            container(animated_logo(app, 30.0, p))
                .width(Length::Fill)
                .center_x(Length::Fill),
            icon_btn_tip(
                icons::SIDEBAR_TOGGLE_SVG,
                16.0,
                p.muted,
                p,
                s.toggle_sidebar,
                Message::ToggleSidebar(compact),
            ),
            space().height(4),
        ]
        .spacing(6)
        .align_x(Horizontal::Center);

        for (tab, icon_bytes, label) in nav_items {
            let active = app.tab == tab;
            let fg = if active { p.accent_ink } else { p.muted };
            let btn = button(container(icons::tinted(icon_bytes, 18.0, fg)).center_x(Length::Fill))
                .width(Length::Fill)
                .padding([10, 0])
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
                        radius: 8.0.into(),
                        ..Default::default()
                    },
                    ..Default::default()
                })
                .on_press(Message::Navigate(tab));
            nav_col = nav_col.push(tip(btn, label, p, tooltip::Position::Right));
        }

        let footer = tip(
            button(
                text(format!("v{APP_VERSION}"))
                    .font(MONO_FONT)
                    .size(9)
                    .color(p.muted),
            )
            .padding([3, 4])
            .style(move |_t, st| ghost_style(p, st))
            .on_press(Message::OpenUrl(crate::app::RELEASES_URL)),
            s.releases,
            p,
            tooltip::Position::Right,
        );

        return container(
            column![
                styled_scroll(nav_col, p).height(Length::Fill),
                footer,
            ]
            .spacing(4)
            .align_x(Horizontal::Center)
            .padding(Padding {
                top: 12.0,
                right: 6.0,
                bottom: 8.0,
                left: 6.0,
            })
            .height(Length::Fill),
        )
        .width(64)
        .height(Length::Fill)
        .style(move |_| panel_style(p))
        .into();
    }

    let nav_item = |tab: NavTab, icon_bytes: &'static [u8], label: &'static str| {
        let active = app.tab == tab;
        let subtle = app.tab == NavTab::NowPlaying && app.prev_tab == tab;
        let fg = if active { p.accent_ink } else { p.text };
        button(
            row![
                icons::tinted(icon_bytes, 18.0, fg),
                text(label).font(DISPLAY_SEMIBOLD).size(13).color(fg),
            ]
            .spacing(12)
            .align_y(Vertical::Center),
        )
        .width(Length::Fill)
        .padding([9, 12])
        .style(move |_t: &Theme, st| button::Style {
            background: Some(Background::Color(if active {
                p.accent
            } else if subtle || matches!(st, button::Status::Hovered) {
                p.surface_alt
            } else {
                Color::TRANSPARENT
            })),
            text_color: fg,
            border: Border {
                radius: 8.0.into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .on_press(Message::Navigate(tab))
    };

    let brand = row![
        animated_logo(app, 28.0, p),
        text("sonora").font(DISPLAY_FONT).size(19).color(p.text),
        space().width(Length::Fill),
        icon_btn_tip(
            icons::SIDEBAR_TOGGLE_SVG,
            16.0,
            p.muted,
            p,
            s.toggle_sidebar,
            Message::ToggleSidebar(compact),
        ),
    ]
    .spacing(8)
    .align_y(Vertical::Center);

    let top_card = container(
        column![
            brand,
            space().height(4),
            nav_item(NavTab::Home, icons::HOME_SVG, s.home),
            nav_item(NavTab::Search, icons::SEARCH_SVG, s.search),
        ]
        .spacing(4),
    )
    .padding(12)
    .width(Length::Fill)
    .style(move |_| panel_style(p));

    let lib_header = row![
        button(
            row![
                icons::tinted(
                    icons::LIBRARY_SVG,
                    16.0,
                    if app.tab == NavTab::Library {
                        p.accent
                    } else {
                        p.muted
                    }
                ),
                text(s.library)
                    .font(DISPLAY_SEMIBOLD)
                    .size(13)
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
        icon_btn_tip(
            icons::PLUS_SVG,
            15.0,
            p.muted,
            p,
            s.create,
            Message::OpenNewPlaylist,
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
        chip_btn(
            s.playlists,
            app.tab == NavTab::Playlists && app.active_playlist_id.is_none(),
            p,
            Message::Navigate(NavTab::Playlists)
        ),
    ]
    .spacing(6)
    .wrap();

    let mut pl_col = column![].spacing(3);
    if app.playlists.is_empty() {
        pl_col = pl_col.push(
            button(
                text(s.create_playlist_cta)
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.accent),
            )
            .padding([8, 8])
            .width(Length::Fill)
            .style(move |_t, st| ghost_style(p, st))
            .on_press(Message::OpenNewPlaylist),
        );
    } else {
        for pl in &app.playlists {
            let active = app.tab == NavTab::Playlists && app.active_playlist_id == Some(pl.id);
            let pinned = app.pinned_playlist_ids.contains(&pl.id);
            let mut title_row = row![
                text(truncate_chars(&pl.name, 19))
                    .font(BODY_FONT)
                    .size(13)
                    .color(if active { p.accent } else { p.text }),
            ]
            .spacing(4)
            .align_y(Vertical::Center);
            if pinned {
                title_row = title_row.push(icons::tinted(icons::PIN_SVG, 11.0, p.accent));
            }
            pl_col = pl_col.push(
                button(
                    row![
                        render_playlist_cover(app, &pl.artworks, 36.0, 6.0, p),
                        column![
                            title_row,
                            text(format!("{} {}", pl.track_count, s.tracks_label))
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
                    background: Some(Background::Color(if active || matches!(st, button::Status::Hovered) {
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

    let footer = row![
        button(
            text(format!("v{APP_VERSION}"))
                .font(MONO_FONT)
                .size(11)
                .color(p.muted),
        )
        .padding([2, 6])
        .style(move |_t, st| ghost_style(p, st))
        .on_press(Message::OpenUrl(crate::app::RELEASES_URL)),
        text("·").font(MONO_FONT).size(11).color(p.muted),
        button(text("Apache-2.0").font(MONO_FONT).size(11).color(p.muted))
            .padding([2, 6])
            .style(move |_t, st| ghost_style(p, st))
            .on_press(Message::OpenUrl(crate::app::LICENSE_URL)),
    ]
    .spacing(2)
    .align_y(Vertical::Center);

    let lib_card = container(
        column![
            lib_header,
            quick_pills,
            styled_scroll(pl_col, p).height(Length::Fill),
            footer,
        ]
        .spacing(10),
    )
    .padding(12)
    .width(Length::Fill)
    .height(Length::Fill)
    .style(move |_| panel_style(p));

    container(column![top_card, lib_card].spacing(8).height(Length::Fill))
        .width(app.sidebar_width.clamp(180.0, 360.0))
        .height(Length::Fill)
        .into()
}

fn render_main<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    main_width: f32,
    _narrow: bool,
) -> Element<'a, Message> {
    let can_back = !app.nav_back.is_empty();
    let can_fwd = !app.nav_forward.is_empty();

    let nav_arrows = row![
        nav_circle_btn(icons::BACK_SVG, can_back, p, s.back, Message::NavBack),
        nav_circle_btn(icons::FORWARD_SVG, can_fwd, p, s.forward, Message::NavForward),
    ]
    .spacing(6)
    .align_y(Vertical::Center);

    let profile_label = if app.profile_name.trim().is_empty() {
        s.settings
    } else {
        app.profile_name.trim()
    };

    let mut top_bar = row![nav_arrows].spacing(10).align_y(Vertical::Center);
    if main_width >= 500.0 && app.tab != NavTab::Search {
        top_bar = top_bar.push(
            button(
                row![
                    icons::tinted(icons::SEARCH_SVG, 14.0, p.muted),
                    text(if main_width >= 680.0 {
                        "Search · Ctrl+K"
                    } else {
                        "Ctrl+K"
                    })
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.muted),
                ]
                .spacing(8)
                .align_y(Vertical::Center),
            )
            .padding([6, 14])
            .style(move |_t, st| button::Style {
                background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
                    p.surface_alt
                } else {
                    p.bg
                })),
                border: Border {
                    radius: 16.0.into(),
                    color: if matches!(st, button::Status::Hovered) {
                        p.border_strong
                    } else {
                        p.border
                    },
                    width: 1.0,
                },
                text_color: p.muted,
                ..Default::default()
            })
            .on_press(Message::Navigate(NavTab::Search)),
        );
    }

    top_bar = top_bar
        .push(space().width(Length::Fill))
        .push(chip_btn(
            s.stats,
            app.tab == NavTab::Stats,
            p,
            Message::Navigate(NavTab::Stats),
        ))
        .push(tip(
            button(
                row![
                    if let Some(uri) = app.profile_avatar_uri.as_deref() {
                        Element::from(render_artwork(app, Some(uri), 22.0, 11.0, p))
                    } else {
                        Element::from(icons::tinted(icons::SETTINGS_SVG, 15.0, p.accent))
                    },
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
                background: Some(Background::Color(
                    if app.tab == NavTab::Settings || matches!(st, button::Status::Hovered) {
                        p.surface_alt
                    } else {
                        p.bg
                    },
                )),
                text_color: p.text,
                border: Border {
                    radius: 16.0.into(),
                    color: if app.tab == NavTab::Settings {
                        p.accent
                    } else {
                        p.border_strong
                    },
                    width: 1.0,
                },
                ..Default::default()
            })
            .on_press(Message::Navigate(NavTab::Settings)),
            s.settings,
            p,
            tooltip::Position::Bottom,
        ));

    let content_area: Element<'_, Message> = if app.tab == NavTab::NowPlaying {
        // Now Playing pins left album cover & scrolls ONLY lyrics column independently
        render_now_playing(app, p, s, main_width)
    } else {
        let body: Element<'_, Message> = match app.tab {
            NavTab::Home => render_home(app, p, s, main_width),
            NavTab::Search => render_search(app, p, s, main_width),
            NavTab::Library => render_library(app, p, s, main_width),
            NavTab::Playlists => render_playlists(app, p, s, main_width),
            NavTab::Stats => render_stats(app, p, s, main_width),
            NavTab::Settings => render_settings(app, p, s),
            NavTab::ArtistDetail => render_artist_detail(app, p, s, main_width),
            NavTab::NowPlaying => unreachable!(),
        };
        styled_scroll(body, p).height(Length::Fill).into()
    };

    container(
        column![
            container(top_bar).height(44).center_y(44),
            content_area,
        ]
        .spacing(10)
        .padding(Padding {
            top: 10.0,
            right: 20.0,
            bottom: 14.0,
            left: 20.0,
        }),
    )
    .width(Length::Fill)
    .height(Length::Fill)
    .style(move |_| panel_style(p))
    .into()
}

fn render_home<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    main_width: f32,
) -> Element<'a, Message> {
    let title_row = row![
        text(s.home).font(DISPLAY_FONT).size(26).color(p.text),
        space().width(Length::Fill),
        button(
            row![
                icons::tinted(icons::REFRESH_SVG, 14.0, p.muted),
                text(s.refresh).font(BODY_FONT).size(12).color(p.muted),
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

    // Android-parity Shortcut Cards: Offline Downloads & Local Audio
    let shortcuts = row![
        shortcut_card(
            icons::DOWNLOAD_SVG,
            s.downloads,
            track_count_label(app.offline_count, s.tracks_label),
            p,
            Message::SetLibraryFilter(LibraryFilter::Downloads),
        ),
        shortcut_card(
            icons::FOLDER_SVG,
            s.local,
            track_count_label(app.local_count, s.tracks_label),
            p,
            Message::SetLibraryFilter(LibraryFilter::Local),
        ),
    ]
    .spacing(12);
    col = col.push(shortcuts);

    // Android-parity Genre / Mood filter chips right on Home
    let genres = [
        "Top Hits Indonesia",
        "Pop",
        "Lo-Fi",
        "Chill",
        "Acoustic",
        "Rock",
        "Jazz",
        "EDM",
    ];
    let mut g_row = row![chip_btn(
        s.all,
        app.home_genre.is_none(),
        p,
        Message::SetHomeGenre(None),
    )]
    .spacing(6);
    for g in genres {
        let active = app.home_genre.as_deref() == Some(g);
        g_row = g_row.push(chip_btn(g, active, p, Message::SetHomeGenre(Some(g.to_string()))));
    }
    col = col.push(g_row.wrap());

    // Spotify-style Quick Picks 2-row compact grid
    let quick_pick_cols = if main_width >= 760.0 {
        3
    } else if main_width >= 440.0 {
        2
    } else {
        1
    };
    let quick_pick_count = quick_pick_cols * 2;
    if !app.history.is_empty() {
        col = col.push(
            text(s.quick_picks)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
        );
        let mut grid = column![].spacing(8);
        let mut hist_idx = 0usize;
        for chunk in app
            .history
            .iter()
            .take(quick_pick_count)
            .collect::<Vec<_>>()
            .chunks(quick_pick_cols)
        {
            let mut r = row![].spacing(8);
            for t in chunk {
                r = r.push(render_quick_pick_tile(app, t, QueueSource::HomeHistory, hist_idx, p));
                hist_idx += 1;
            }
            for _ in chunk.len()..quick_pick_cols {
                r = r.push(space().width(Length::Fill));
            }
            grid = grid.push(r);
        }
        col = col.push(grid);
    }

    // Artists circular strip — responsive to main_width
    let artists = app.home_artists();
    if !artists.is_empty() {
        col = col.push(
            text(s.artists)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
        );
        let count = ((main_width / 96.0).floor() as usize).clamp(3, 8);
        let mut strip = row![].spacing(14);
        for (name, art) in artists.into_iter().take(count) {
            strip = strip.push(
                button(
                    column![
                        render_artwork(app, art.as_deref(), 64.0, 32.0, p),
                        text(truncate_chars(&name, 12))
                            .font(BODY_FONT)
                            .size(12)
                            .color(p.text),
                    ]
                    .spacing(6)
                    .align_x(Horizontal::Center)
                    .width(78),
                )
                .padding(6)
                .style(move |_t, st| button::Style {
                    background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
                        p.surface_alt
                    } else {
                        Color::TRANSPARENT
                    })),
                    border: Border {
                        radius: 10.0.into(),
                        ..Default::default()
                    },
                    text_color: p.text,
                    ..Default::default()
                })
                .on_press(Message::OpenArtist(name, art)),
            );
        }
        col = col.push(strip.wrap());
    }

    col = col.push(
        row![
            text(s.popular_on_youtube)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
            if app.discovery_loading {
                Element::from(text(s.loading).font(MONO_FONT).size(11).color(p.accent))
            } else {
                Element::from(space().width(0))
            },
        ]
        .spacing(10)
        .align_y(Vertical::Center),
    );
    if let Some(err) = app.discovery_error.as_deref() {
        col = col.push(
            container(
                row![
                    text(truncate_chars(err, 72))
                        .font(BODY_FONT)
                        .size(13)
                        .color(p.warn),
                    space().width(Length::Fill),
                    accent_btn(s.refresh, p, Message::RefreshDiscovery),
                ]
                .spacing(10)
                .align_y(Vertical::Center),
            )
            .padding([12, 14])
            .width(Length::Fill)
            .style(move |_| card_style_alt(p)),
        );
    }
    if app.discovery_loading && app.discovery_tracks.is_empty() {
        col = col.push(skeleton_rows(6, p));
    } else if app.discovery_tracks.is_empty() {
        let msg = if app.offline_mode {
            "Offline mode is on. Turn it off in Settings to load YouTube picks."
        } else {
            s.empty_home
        };
        col = col.push(
            container(
                column![
                    text(msg).font(BODY_FONT).size(14).color(p.muted),
                    row![
                        accent_btn(s.refresh, p, Message::RefreshDiscovery),
                        ghost_btn(s.search, p, Message::Navigate(NavTab::Search)),
                        ghost_btn(s.scan_music, p, Message::AddDefaultMusicFolder),
                    ]
                    .spacing(10)
                    .wrap(),
                ]
                .spacing(12),
            )
            .padding(20)
            .width(Length::Fill)
            .style(move |_| card_style(p)),
        );
    } else {
        col = col.push(render_track_header(p, s, main_width >= 560.0));
        for (idx, t) in app.discovery_tracks.iter().take(14).enumerate() {
            col = col.push(render_track_row(app, t, QueueSource::HomeDiscovery, idx, idx, p, s, main_width));
        }
    }

    if app.history.len() > quick_pick_count {
        col = col.push(
            text(s.more_from_history)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
        );
        for (idx, t) in app.history.iter().skip(quick_pick_count).take(8).enumerate() {
            col = col.push(render_track_row(
                app,
                t,
                QueueSource::HomeHistory,
                quick_pick_count + idx,
                idx,
                p,
                s,
                main_width,
            ));
        }
    }

    col.into()
}

fn render_quick_pick_tile<'a>(
    app: &'a SonoraApp,
    track: &'a Track,
    source: QueueSource,
    idx: usize,
    p: Palette,
) -> Element<'a, Message> {
    let is_active = app.queue.current().map(|c| c.id == track.id).unwrap_or(false);
    button(
        row![
            render_artwork(app, track.artwork_uri.as_deref(), 52.0, 6.0, p),
            column![
                text(truncate_chars(&track.title, 22))
                    .font(DISPLAY_SEMIBOLD)
                    .size(13)
                    .color(if is_active { p.accent } else { p.text }),
                text(truncate_chars(&track.artist, 18))
                    .font(BODY_FONT)
                    .size(11)
                    .color(p.muted),
            ]
            .spacing(1)
            .width(Length::Fill),
            if is_active && app.is_playing {
                eq_bars(app, p.accent)
            } else {
                icons::tinted(icons::PLAY_SVG, 14.0, p.accent).into()
            },
        ]
        .spacing(10)
        .align_y(Vertical::Center),
    )
    .width(Length::Fill)
    .padding(Padding {
        top: 0.0,
        right: 12.0,
        bottom: 0.0,
        left: 0.0,
    })
    .style(move |_t, st| button::Style {
        background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
            p.surface_hover
        } else {
            p.surface_alt
        })),
        border: Border {
            radius: 6.0.into(),
            ..Default::default()
        },
        text_color: p.text,
        ..Default::default()
    })
    .on_press(Message::PlayFromContext {
        source,
        index: idx,
    })
    .into()
}

fn render_grid_card<'a>(
    app: &'a SonoraApp,
    track: &'a Track,
    source: QueueSource,
    idx: usize,
    p: Palette,
    select_mode: bool,
    selected: bool,
) -> Element<'a, Message> {
    let on_press = if select_mode {
        Message::ToggleSelectTrack(track.id.clone())
    } else {
        Message::PlayFromContext {
            source,
            index: idx,
        }
    };
    button(
        column![
            render_artwork(app, track.artwork_uri.as_deref(), 124.0, 8.0, p),
            text(truncate_chars(&track.title, 18))
                .font(DISPLAY_SEMIBOLD)
                .size(13)
                .color(if selected { p.accent } else { p.text }),
            text(truncate_chars(&track.artist, 18))
                .font(BODY_FONT)
                .size(11)
                .color(p.muted),
        ]
        .spacing(6),
    )
    .padding(12)
    .style(move |_t, st| button::Style {
        background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
            p.surface_hover
        } else {
            p.surface_alt
        })),
        border: Border {
            radius: 10.0.into(),
            color: if selected { p.accent } else { Color::TRANSPARENT },
            width: if selected { 2.0 } else { 0.0 },
        },
        text_color: p.text,
        ..Default::default()
    })
    .on_press(on_press)
    .into()
}

fn render_search<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    main_width: f32,
) -> Element<'a, Message> {
    let mut bar = row![
        styled_input(
            s.search_placeholder,
            &app.search_query,
            p,
            Message::SearchInput,
            Message::SubmitSearch
        )
        .id(iced::widget::Id::new("sonora-search-input")),
    ]
    .spacing(8)
    .align_y(Vertical::Center);
    if !app.search_query.is_empty() {
        bar = bar.push(icon_btn_tip(
            icons::CLOSE_SVG,
            15.0,
            p.muted,
            p,
            s.clear,
            Message::ClearSearchInput,
        ));
    }
    bar = bar.push(accent_btn(s.search, p, Message::SubmitSearch));

    let mut col = column![text(s.search).font(DISPLAY_FONT).size(26).color(p.text), bar].spacing(14);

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
    if !app.search_query.trim().is_empty() {
        let mut cat_row = row![].spacing(6);
        for cat in categories {
            cat_row = cat_row.push(chip_btn(cat, false, p, Message::UseSuggestion(cat.to_string())));
        }
        col = col.push(cat_row.wrap());
    }

    if !app.search_history.is_empty() && app.suggestions.is_empty() {
        col = col.push(
            row![
                text(s.recent_searches)
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.muted),
                space().width(Length::Fill),
                ghost_btn(s.clear, p, Message::ClearSearchHistory),
            ]
            .align_y(Vertical::Center),
        );
        let mut hchips = row![].spacing(6);
        for h in app.search_history.iter().take(6) {
            hchips = hchips.push(chip_btn(h, false, p, Message::UseSuggestion(h.clone())));
        }
        col = col.push(hchips.wrap());
    }

    if !app.suggestions.is_empty() {
        let mut sug_row = row![].spacing(6);
        for item in app.suggestions.iter().take(6) {
            sug_row = sug_row.push(chip_btn(item, false, p, Message::UseSuggestion(item.clone())));
        }
        col = col.push(sug_row.wrap());
    }

    if app.search_query.trim().is_empty() {
        // Android-parity blank Search: Browse 2-4 col tile grid + Popular Right Now
        col = col.push(
            text(s.browse_genres)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
        );
        let cols = if main_width >= 760.0 {
            4
        } else if main_width >= 480.0 {
            2
        } else {
            1
        };
        let mut grid = column![].spacing(8);
        for chunk in categories.chunks(cols) {
            let mut r = row![].spacing(8);
            for cat in chunk {
                r = r.push(
                    button(
                        row![
                            icons::tinted(icons::EQ_SVG, 18.0, p.accent),
                            text(*cat)
                                .font(DISPLAY_SEMIBOLD)
                                .size(13)
                                .color(p.text),
                        ]
                        .spacing(10)
                        .align_y(Vertical::Center),
                    )
                    .width(Length::Fill)
                    .padding([16, 14])
                    .style(move |_t, st| button::Style {
                        background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
                            p.border
                        } else {
                            p.surface_alt
                        })),
                        border: Border {
                            radius: 8.0.into(),
                            color: p.border,
                            width: 1.0,
                        },
                        text_color: p.text,
                        ..Default::default()
                    })
                    .on_press(Message::UseSuggestion((*cat).to_string())),
                );
            }
            for _ in chunk.len()..cols {
                r = r.push(space().width(Length::Fill));
            }
            grid = grid.push(r);
        }
        col = col.push(grid);

        col = col.push(
            row![
                text(s.popular_right_now)
                    .font(DISPLAY_SEMIBOLD)
                    .size(16)
                    .color(p.text),
                space().width(Length::Fill),
                ghost_btn(s.refresh, p, Message::RefreshDiscovery),
            ]
            .align_y(Vertical::Center),
        );
        if app.discovery_loading && app.discovery_tracks.is_empty() {
            col = col.push(skeleton_rows(5, p));
        } else {
            let fallback: &'a [Track] = if !app.discovery_tracks.is_empty() {
                &app.discovery_tracks
            } else {
                &app.history
            };
            if fallback.is_empty() {
                col = col.push(empty_state(icons::SEARCH_SVG, s.empty_home, p));
            } else {
                col = col.push(render_track_header(p, s, main_width >= 560.0));
                for (idx, t) in fallback.iter().take(12).enumerate() {
                    col = col.push(render_track_row(app, t, QueueSource::SearchFallback, idx, idx, p, s, main_width));
                }
            }
        }
    } else if app.is_searching {
        col = col.push(skeleton_rows(6, p));
    }

    if !app.search_query.trim().is_empty() && !app.local_search_results.is_empty() {
        col = col.push(
            text(format!("{} ({})", s.local, app.local_search_results.len()))
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
        );
        col = col.push(render_track_header(p, s, main_width >= 560.0));
        for (idx, t) in app.local_search_results.iter().enumerate() {
            col = col.push(render_track_row(app, t, QueueSource::SearchLocal, idx, idx, p, s, main_width));
        }
    }

    if !app.search_query.trim().is_empty() {
        if let Some(err) = app.search_error.as_deref() {
            col = col.push(
                container(
                    row![
                        text(truncate_chars(err, 72))
                            .font(BODY_FONT)
                            .size(13)
                            .color(p.warn),
                        space().width(Length::Fill),
                        accent_btn(s.refresh, p, Message::SubmitSearch),
                    ]
                    .spacing(10)
                    .align_y(Vertical::Center),
                )
                .padding([12, 14])
                .width(Length::Fill)
                .style(move |_| card_style_alt(p)),
            );
        } else if app.offline_mode {
            col = col.push(
                text("Offline mode is on — showing local & downloaded matches only.")
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.muted),
            );
        } else if !app.search_results.is_empty() {
            let local_ids: std::collections::HashSet<&str> = app
                .local_search_results
                .iter()
                .map(|t| t.id.as_str())
                .collect();
            let yt_refs: Vec<&'a Track> = app
                .search_results
                .iter()
                .filter(|t| !local_ids.contains(t.id.as_str()))
                .collect();
            if !yt_refs.is_empty() {
                col = col.push(
                    text("YouTube Music")
                        .font(DISPLAY_SEMIBOLD)
                        .size(16)
                        .color(p.text),
                );
                col = col.push(render_track_header(p, s, main_width >= 560.0));
                for (idx, t) in yt_refs.iter().enumerate() {
                    col = col.push(render_track_row(
                        app,
                        t,
                        QueueSource::SearchYouTube,
                        idx,
                        idx,
                        p,
                        s,
                        main_width,
                    ));
                }
            }
        } else if !app.is_searching && app.local_search_results.is_empty() {
            col = col.push(empty_state(icons::SEARCH_SVG, s.no_results, p));
        }
    }

    col.into()
}

fn render_library<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    main_width: f32,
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
    ]
    .spacing(6)
    .wrap();

    let mut controls = row![
        styled_input(
            s.filter_library_placeholder,
            &app.library_search,
            p,
            Message::LibrarySearchInput,
            Message::Noop
        ),
    ]
    .spacing(8)
    .align_y(Vertical::Center);
    if !app.library_search.is_empty() {
        controls = controls.push(icon_btn_tip(
            icons::CLOSE_SVG,
            14.0,
            p.muted,
            p,
            s.clear,
            Message::LibrarySearchInput(String::new()),
        ));
    }
    let controls = controls
        .push(chip_btn(
            if app.select_mode { s.done } else { s.select },
            app.select_mode,
            p,
            Message::ToggleSelectMode
        ))
        .push(ghost_btn(app.library_sort.label(), p, Message::CycleLibrarySort))
        .push(icon_btn_tip(
            if app.library_grid {
                icons::LIST_SVG
            } else {
                icons::GRID_SVG
            },
            16.0,
            p.muted,
            p,
            if app.library_grid { "List" } else { "Grid" },
            Message::ToggleLibraryGrid,
        ));

    let mut col = column![
        text(s.library).font(DISPLAY_FONT).size(26).color(p.text),
        chips,
        controls,
    ]
    .spacing(12);

    if app.select_mode {
        let count = app.selected_track_ids.len();
        col = col.push(
            container(
                row![
                    text(format!("{count} {}", s.tracks_label))
                        .font(MONO_FONT)
                        .size(12)
                        .color(p.text),
                    ghost_btn("Select all", p, Message::ToggleSelectAll),
                    space().width(Length::Fill),
                    action_btn_enabled(s.liked, count > 0, p, Message::BulkLikeSelected),
                    action_btn_enabled(s.delete, count > 0, p, Message::RequestBulkDelete),
                ]
                .spacing(8)
                .align_y(Vertical::Center),
            )
            .padding([8, 12])
            .style(move |_| card_style_alt(p)),
        );
        if app.confirm_bulk_delete {
            col = col.push(
                container(
                    row![
                        text(if app.library_filter == LibraryFilter::Downloads {
                            format!("Remove {count} offline downloads?")
                        } else {
                            format!("Delete {count} tracks from library?")
                        })
                        .font(BODY_FONT)
                        .size(13)
                        .color(p.text),
                        space().width(Length::Fill),
                        accent_btn(s.confirm, p, Message::BulkDeleteSelected),
                        ghost_btn(s.cancel, p, Message::CancelBulkDelete),
                    ]
                    .spacing(8)
                    .align_y(Vertical::Center),
                )
                .padding([8, 12])
                .style(move |_| card_style_alt(p)),
            );
        }
    }

    if let Some(tid) = app.confirm_delete_track.clone() {
        col = col.push(
            container(
                row![
                    text(s.delete_track_q)
                        .font(BODY_FONT)
                        .size(13)
                        .color(p.text),
                    space().width(Length::Fill),
                    accent_btn(s.confirm, p, Message::ConfirmDeleteTrack(tid)),
                    ghost_btn(s.cancel, p, Message::CancelConfirmDeleteTrack),
                ]
                .spacing(8)
                .align_y(Vertical::Center),
            )
            .padding([8, 12])
            .style(move |_| card_style_alt(p)),
        );
    }

    let visible_refs = app.visible_library_tracks();
    let total_visible = visible_refs.len();
    let shown_refs = &visible_refs[..total_visible.min(MAX_LIBRARY_VISIBLE_ROWS)];
    if shown_refs.is_empty() {
        col = col.push(empty_state(icons::MUSIC_NOTE_SVG, s.empty_library, p));
    } else if app.library_grid {
        let per_row = ((main_width / 160.0).floor() as usize).clamp(2, 6);
        let mut idx = 0usize;
        for chunk in shown_refs.chunks(per_row) {
            let mut r = row![].spacing(12);
            for t in chunk {
                let sel = app.selected_track_ids.contains(&t.id);
                r = r.push(render_grid_card(
                    app,
                    t,
                    QueueSource::LibraryFiltered,
                    idx,
                    p,
                    app.select_mode,
                    sel,
                ));
                idx += 1;
            }
            col = col.push(r);
        }
    } else {
        col = col.push(render_track_header(p, s, main_width >= 560.0));
        for (idx, t) in shown_refs.iter().enumerate() {
            col = col.push(render_track_row(
                app,
                t,
                QueueSource::LibraryFiltered,
                idx,
                idx,
                p,
                s,
                main_width,
            ));
        }
    }
    if total_visible > MAX_LIBRARY_VISIBLE_ROWS {
        col = col.push(
            text(format!(
                "Showing {} of {} tracks — use search to narrow results",
                MAX_LIBRARY_VISIBLE_ROWS, total_visible
            ))
            .font(MONO_FONT)
            .size(11)
            .color(p.muted),
        );
    }

    col.into()
}

fn render_playlists<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    main_width: f32,
) -> Element<'a, Message> {
    let mut col = column![text(s.playlists).font(DISPLAY_FONT).size(26).color(p.text)].spacing(14);

    if let Some(pid) = app.active_playlist_id {
        let pl_artworks: Vec<String> = app
            .playlists
            .iter()
            .find(|p| p.id == pid)
            .map(|p| p.artworks.clone())
            .unwrap_or_default();
        let total_pl_ms: u64 = app.playlist_entries.iter().map(|e| e.track.duration_ms).sum();
        let pl_meta = format!(
            "{} · {}",
            track_count_label(app.playlist_entries.len(), s.tracks_label),
            format_duration_human(total_pl_ms)
        );
        col = col.push(
            row![
                icon_btn_tip(
                    icons::BACK_SVG,
                    16.0,
                    p.text,
                    p,
                    s.back,
                    Message::OpenPlaylist(None),
                ),
                render_playlist_cover(app, &pl_artworks, 84.0, 10.0, p),
                column![
                    styled_input(
                        s.new_playlist,
                        &app.playlist_rename_input,
                        p,
                        Message::PlaylistRenameInput,
                        Message::RenameActivePlaylist
                    ),
                    text(pl_meta).font(MONO_FONT).size(12).color(p.muted),
                ]
                .spacing(6)
                .width(Length::Fill),
                ghost_btn(s.rename, p, Message::RenameActivePlaylist),
                icon_btn_tip(
                    icons::TRASH_SVG,
                    16.0,
                    p.muted,
                    p,
                    s.delete,
                    Message::DeletePlaylist(pid),
                ),
            ]
            .spacing(10)
            .align_y(Vertical::Center),
        );

        let has_entries = !app.playlist_entries.is_empty();
        let has_yt_to_dl = app
            .playlist_entries
            .iter()
            .any(|e| e.track.source == TrackSource::YouTube);
        let mut top_bar = row![
            action_btn_enabled(
                s.play_all,
                has_entries,
                p,
                Message::PlayPlaylistEntry {
                    index: 0,
                    shuffle: false
                }
            ),
            action_btn_enabled(
                s.shuffle,
                has_entries,
                p,
                Message::PlayPlaylistEntry {
                    index: 0,
                    shuffle: true
                }
            ),
            action_btn_enabled(
                s.download_all,
                has_yt_to_dl,
                p,
                Message::DownloadPlaylistAll
            ),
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
            top_bar = top_bar.push(chip_btn(s.undo, true, p, Message::UndoPlaylistRemove));
        }
        col = col.push(top_bar.wrap());

        if app.confirm_delete_playlist == Some(pid) {
            col = col.push(
                container(
                    row![
                        text(s.delete_playlist_q)
                            .font(BODY_FONT)
                            .size(13)
                            .color(p.text),
                        space().width(Length::Fill),
                        accent_btn(s.confirm, p, Message::ConfirmDeletePlaylist(pid)),
                        ghost_btn(s.cancel, p, Message::CancelConfirmDelete),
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
            col = col.push(empty_state(icons::PLAYLIST_SVG, s.empty_library, p));
        } else {
            for (idx, entry) in app.playlist_entries.iter().enumerate() {
                let tid = entry.track.id.clone();
                let is_active = app
                    .queue
                    .current()
                    .map(|c| c.id == entry.track.id)
                    .unwrap_or(false);
                let dec = entry.repeat_count.saturating_sub(1).max(1);
                let inc = (entry.repeat_count + 1).min(20);

                let mut controls = row![
                    action_btn_enabled(
                        "-",
                        entry.repeat_count > 1,
                        p,
                        Message::ChangePlaylistRepeat(pid, tid.clone(), dec)
                    ),
                    text(format!("{}×", entry.repeat_count))
                        .font(MONO_FONT)
                        .size(11)
                        .color(if entry.repeat_count > 1 {
                            p.accent
                        } else {
                            p.muted
                        }),
                    action_btn_enabled(
                        "+",
                        entry.repeat_count < 20,
                        p,
                        Message::ChangePlaylistRepeat(pid, tid.clone(), inc)
                    ),
                ]
                .spacing(2)
                .align_y(Vertical::Center);

                controls = controls
                    .push(maybe_icon_btn(
                        icons::UP_SVG,
                        idx > 0,
                        p,
                        Message::MovePlaylistItem(pid, idx, idx.saturating_sub(1)),
                    ))
                    .push(maybe_icon_btn(
                        icons::DOWN_SVG,
                        idx + 1 < len,
                        p,
                        Message::MovePlaylistItem(pid, idx, (idx + 1).min(len - 1)),
                    ))
                    .push(icon_btn_tip(
                        icons::MORE_SVG,
                        15.0,
                        p.muted,
                        p,
                        s.more_actions,
                        Message::OpenTrackMenu(Some(entry.track.clone())),
                    ))
                    .push(icon_btn_tip(
                        icons::CLOSE_SVG,
                        14.0,
                        p.muted,
                        p,
                        s.delete,
                        Message::RemoveFromPlaylist(pid, tid),
                    ));

                let max_chars = ((main_width - 280.0).max(90.0) / 7.5) as usize;
                let row_card = container(
                    row![
                        render_artwork(app, entry.track.artwork_uri.as_deref(), 42.0, 6.0, p),
                        if is_active && app.is_playing {
                            eq_bars(app, p.accent)
                        } else {
                            text(format!("{:02}", idx + 1))
                                .font(MONO_FONT)
                                .size(11)
                                .color(p.muted)
                                .into()
                        },
                        button(
                            column![
                                text(truncate_chars(&entry.track.title, max_chars))
                                    .font(BODY_FONT)
                                    .size(14)
                                    .color(if is_active { p.accent } else { p.text }),
                                text(truncate_chars(&entry.track.artist, max_chars))
                                    .font(BODY_FONT)
                                    .size(12)
                                    .color(p.muted),
                            ]
                            .spacing(2),
                        )
                        .width(Length::Fill)
                        .style(transparent_btn)
                        .on_press(Message::PlayPlaylistEntry {
                            index: idx,
                            shuffle: false
                        }),
                        text(format_duration_ms(entry.track.duration_ms))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.muted),
                        controls,
                    ]
                    .spacing(10)
                    .align_y(Vertical::Center),
                )
                .padding([6, 10])
                .style(move |_| row_bg_style(p, is_active));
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
        )
        .id(iced::widget::Id::new("sonora-playlist-name-input")),
        accent_btn(s.create, p, Message::CreatePlaylist),
        ghost_btn(s.import_playlist, p, Message::OpenImportModal),
    ]
    .spacing(10);
    col = col.push(create_row);

    if app.playlists.is_empty() {
        col = col.push(empty_state(icons::PLAYLIST_SVG, s.no_playlists, p));
    } else {
        for pl in &app.playlists {
            let pinned = app.pinned_playlist_ids.contains(&pl.id);
            col = col.push(
                button(
                    row![
                        render_playlist_cover(app, &pl.artworks, 48.0, 8.0, p),
                        text(truncate_chars(&pl.name, 40))
                            .font(DISPLAY_SEMIBOLD)
                            .size(15)
                            .color(p.text),
                        if pinned {
                            Element::from(icons::tinted(icons::PIN_SVG, 13.0, p.accent))
                        } else {
                            Element::from(space().width(0))
                        },
                        space().width(Length::Fill),
                        text(format!("{} {}", pl.track_count, s.tracks_label))
                            .font(MONO_FONT)
                            .size(12)
                            .color(p.muted),
                    ]
                    .spacing(12)
                    .align_y(Vertical::Center),
                )
                .width(Length::Fill)
                .padding([10, 14])
                .style(move |_t, st| button::Style {
                    background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
                        p.border
                    } else {
                        p.surface_alt
                    })),
                    text_color: p.text,
                    border: Border {
                        radius: 10.0.into(),
                        ..Default::default()
                    },
                    ..Default::default()
                })
                .on_press(Message::OpenPlaylist(Some(pl.id))),
            );
        }
    }

    col.into()
}

fn render_artist_detail<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    main_width: f32,
) -> Element<'a, Message> {
    let header = row![
        icon_btn_tip(
            icons::BACK_SVG,
            18.0,
            p.text,
            p,
            s.back,
            Message::CloseArtist,
        ),
        render_artwork(app, app.active_artist_avatar.as_deref(), 84.0, 42.0, p),
        column![
            text(truncate_chars(&app.active_artist, 32))
                .font(DISPLAY_FONT)
                .size(26)
                .color(p.text),
            text(format!("{} {}", app.artist_tracks.len(), s.tracks_label))
                .font(MONO_FONT)
                .size(12)
                .color(p.muted),
            row![
                action_btn_enabled(
                    s.play_all,
                    !app.artist_tracks.is_empty(),
                    p,
                    Message::PlayFromContext {
                        source: QueueSource::ArtistTracks,
                        index: 0,
                    }
                ),
                action_btn_enabled(
                    s.shuffle,
                    !app.artist_tracks.is_empty(),
                    p,
                    Message::ShuffleArtistTracks,
                ),
            ]
            .spacing(8),
        ]
        .spacing(6),
    ]
    .spacing(14)
    .align_y(Vertical::Center);

    let mut col = column![header].spacing(16);
    if app.artist_loading {
        col = col.push(skeleton_rows(4, p));
    }
    if let Some(err) = app.artist_error.as_deref() {
        col = col.push(
            container(
                row![
                    text(truncate_chars(err, 72))
                        .font(BODY_FONT)
                        .size(13)
                        .color(p.warn),
                    space().width(Length::Fill),
                    accent_btn(s.refresh, p, Message::RetryArtist),
                ]
                .spacing(10)
                .align_y(Vertical::Center),
            )
            .padding([12, 14])
            .width(Length::Fill)
            .style(move |_| card_style_alt(p)),
        );
    }
    if app.artist_tracks.is_empty() && !app.artist_loading && app.artist_error.is_none() {
        col = col.push(empty_state(icons::MUSIC_NOTE_SVG, s.no_artist_tracks, p));
    } else if !app.artist_tracks.is_empty() {
        col = col.push(render_track_header(p, s, main_width >= 560.0));
        for (idx, t) in app.artist_tracks.iter().enumerate() {
            col = col.push(render_track_row(
                app,
                t,
                QueueSource::ArtistTracks,
                idx,
                idx,
                p,
                s,
                main_width,
            ));
        }
    }

    col.into()
}

fn render_now_playing<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    main_width: f32,
) -> Element<'a, Message> {
    let Some(track) = app.queue.current() else {
        return column![
            ghost_btn(s.back, p, Message::CloseNowPlaying),
            empty_state(icons::MUSIC_NOTE_SVG, s.empty_queue, p),
        ]
        .spacing(12)
        .into();
    };

    let side_by_side = main_width >= 680.0;
    let art_size = if side_by_side {
        if main_width >= 900.0 { 268.0 } else { 220.0 }
    } else {
        96.0
    };
    let source_badge = match app.active_stream_client.as_deref() {
        Some("OFFLINE") => "Offline",
        Some("LOCAL") => "Local",
        _ => track.source.label(),
    };

    let hero_art: Element<'a, Message> = if let Some(handle) = app
        .now_playing_artwork
        .as_ref()
        .filter(|(k, _)| track.artwork_uri.as_deref() == Some(k.as_str()))
        .map(|(_, h)| h.clone())
    {
        container(
            iced_image::Image::new(handle)
                .width(Length::Fixed(art_size))
                .height(Length::Fixed(art_size))
                .content_fit(iced::ContentFit::Cover)
                .border_radius(if side_by_side { 14.0 } else { 10.0 }),
        )
        .width(art_size)
        .height(art_size)
        .into()
    } else {
        render_artwork(
            app,
            track.artwork_uri.as_deref(),
            art_size,
            if side_by_side { 14.0 } else { 10.0 },
            p,
        )
    };

    let meta_badges = row![
        text(truncate_chars(&track.artist, if side_by_side { 28 } else { 20 }))
            .font(BODY_FONT)
            .size(13)
            .color(p.muted),
        container(text(source_badge).font(MONO_FONT).size(10).color(p.accent))
            .padding([2, 8])
            .style(move |_| card_style_alt(p)),
        if app.queue.current_repeat_target() > 1 {
            Element::from(
                container(
                    text(format!(
                        "Repeat {}/{}",
                        app.queue.current_iteration,
                        app.queue.current_repeat_target()
                    ))
                    .font(MONO_FONT)
                    .size(10)
                    .color(p.accent),
                )
                .padding([2, 8])
                .style(move |_| card_style_alt(p)),
            )
        } else {
            Element::from(space().width(0))
        },
    ]
    .spacing(8)
    .align_y(Vertical::Center)
    .wrap();

    let actions_row = row![
        icon_btn_tip(
            if track.is_liked {
                icons::HEART_FILLED_SVG
            } else {
                icons::HEART_SVG
            },
            if side_by_side { 20.0 } else { 17.0 },
            if track.is_liked { p.accent } else { p.muted },
            p,
            s.liked,
            Message::ToggleLike(track.clone()),
        ),
        icon_btn_tip(
            icons::LIST_PLUS_SVG,
            if side_by_side { 20.0 } else { 17.0 },
            p.muted,
            p,
            s.add_to_playlist,
            Message::OpenPlaylistPicker(Some(track.clone())),
        ),
        if track.source == TrackSource::YouTube {
            let is_saved = app.downloaded_ids.contains(&track.id);
            let is_dl = app.downloading_ids.contains(&track.id);
            icon_btn_tip(
                if is_saved {
                    icons::CHECK_SVG
                } else {
                    icons::DOWNLOAD_SVG
                },
                if side_by_side { 18.0 } else { 16.0 },
                if is_saved || is_dl { p.accent } else { p.muted },
                p,
                if is_saved {
                    "Saved offline"
                } else {
                    s.download_offline
                },
                if is_saved {
                    Message::Noop
                } else {
                    Message::DownloadTrackOffline(track.clone())
                },
            )
        } else {
            space().width(0).into()
        },
        ghost_btn(format_speed_label(app.speed), p, Message::CycleSpeed),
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
    .spacing(6)
    .align_y(Vertical::Center)
    .wrap();

    let left_col: Element<'a, Message> = if side_by_side {
        let mut up_next_items = column![].spacing(4);
        if let Some(cur_idx) = app.queue.current_index {
            for (offset, t) in app.queue.items.iter().skip(cur_idx + 1).take(3).enumerate() {
                let q_idx = cur_idx + 1 + offset;
                up_next_items = up_next_items.push(
                    button(
                        row![
                            render_artwork(app, t.artwork_uri.as_deref(), 32.0, 5.0, p),
                            column![
                                text(truncate_chars(&t.title, 26))
                                    .font(BODY_FONT)
                                    .size(12)
                                    .color(p.text),
                                text(truncate_chars(&t.artist, 22))
                                    .font(BODY_FONT)
                                    .size(10)
                                    .color(p.muted),
                            ]
                            .spacing(1)
                            .width(Length::Fill),
                        ]
                        .spacing(8)
                        .align_y(Vertical::Center),
                    )
                    .width(Length::Fill)
                    .padding([4, 6])
                    .style(move |_t, st| button::Style {
                        background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
                            p.surface_hover
                        } else {
                            Color::TRANSPARENT
                        })),
                        border: Border {
                            radius: 6.0.into(),
                            ..Default::default()
                        },
                        text_color: p.text,
                        ..Default::default()
                    })
                    .on_press(Message::JumpToQueueIndex(q_idx)),
                );
            }
        }
        let has_up_next = app
            .queue
            .current_index
            .map(|i| i + 1 < app.queue.items.len())
            .unwrap_or(false);

        let mut stack_col = column![
            hero_art,
            text(truncate_chars(&track.title, 42))
                .font(DISPLAY_FONT)
                .size(21)
                .color(p.text),
            meta_badges,
            actions_row,
            space().height(2),
            now_playing_visualizer(app, p),
        ]
        .spacing(10)
        .align_x(Horizontal::Center);

        if has_up_next {
            stack_col = stack_col.push(
                container(
                    column![
                        text("UP NEXT")
                            .font(MONO_FONT)
                            .size(10)
                            .color(p.muted),
                        up_next_items,
                    ]
                    .spacing(6),
                )
                .padding([10, 10])
                .width(Length::Fill)
                .style(move |_| card_style_alt(p)),
            );
        }

        styled_scroll(stack_col, p)
            .width(Length::Fixed(300.0))
            .height(Length::Fill)
            .into()
    } else {
        // Horizontal compact header gives Lyrics ~200px more height on narrow screens
        row![
            hero_art,
            column![
                text(truncate_chars(&track.title, 32))
                    .font(DISPLAY_SEMIBOLD)
                    .size(16)
                    .color(p.text),
                meta_badges,
                actions_row,
            ]
            .spacing(5)
            .width(Length::Fill),
        ]
        .spacing(12)
        .align_y(Vertical::Center)
        .width(Length::Fill)
        .into()
    };

    let mut lyrics_list = column![].spacing(6);
    if app.lyrics_loading {
        lyrics_list = lyrics_list.push(text(s.loading).font(BODY_FONT).size(13).color(p.muted));
    } else if app.lyrics_lines.is_empty() {
        lyrics_list = lyrics_list.push(empty_state(icons::LYRICS_SVG, s.no_lyrics, p));
    } else {
        let active_idx = app.active_lyric_index();
        for (idx, line) in app.lyrics_lines.iter().enumerate() {
            let is_active = active_idx == Some(idx);
            let main_txt = text(&line.text)
                .font(if is_active { DISPLAY_FONT } else { BODY_FONT })
                .size(if is_active { 19 } else { 15 })
                .color(if is_active { p.accent } else { p.muted });
            let content_el: Element<'a, Message> = if app.romanize_lyrics {
                if let Some(rom) = app.lyrics_romanized.get(idx).and_then(|r| r.as_deref()) {
                    column![
                        main_txt,
                        text(rom)
                            .font(MONO_FONT)
                            .size(if is_active { 12 } else { 11 })
                            .color(if is_active {
                                Color { a: 0.85, ..p.text }
                            } else {
                                Color { a: 0.72, ..p.muted }
                            }),
                    ]
                    .spacing(2)
                    .into()
                } else {
                    main_txt.into()
                }
            } else {
                main_txt.into()
            };
            if let Some(ts) = line.time_ms {
                lyrics_list = lyrics_list.push(
                    button(content_el)
                        .width(Length::Fill)
                        .padding([5, 8])
                        .style(move |_t, st| ghost_style(p, st))
                        .on_press(Message::SeekToMs(ts)),
                );
            } else {
                lyrics_list = lyrics_list.push(container(content_el).padding([5, 8]));
            }
        }
    }

    let mut header_actions = row![].spacing(8).align_y(Vertical::Center);
    if app.lyrics_has_romanizable {
        header_actions = header_actions.push(chip_btn(
            "Rom",
            app.romanize_lyrics,
            p,
            Message::ToggleRomanizeLyrics,
        ));
    }
    header_actions = header_actions.push(action_btn_enabled(
        s.share_card,
        !app.lyrics_lines.is_empty(),
        p,
        Message::ExportLyricCard,
    ));

    let lyrics_pane = column![
        row![
            text(s.lyrics)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
            space().width(Length::Fill),
            header_actions,
        ]
        .align_y(Vertical::Center),
        container(space().width(Length::Fill).height(1)).style(move |_| container::Style {
            background: Some(Background::Color(p.border)),
            ..Default::default()
        }),
        styled_scroll(lyrics_list, p)
            .id(iced::widget::Id::new("sonora-lyrics-scroll"))
            .height(Length::Fill),
    ]
    .spacing(10)
    .width(Length::Fill)
    .height(Length::Fill);

    let body: Element<'a, Message> = if side_by_side {
        row![
            left_col,
            container(space().width(1).height(Length::Fill)).style(move |_| container::Style {
                background: Some(Background::Color(p.border)),
                ..Default::default()
            }),
            lyrics_pane,
        ]
        .spacing(24)
        .height(Length::Fill)
        .into()
    } else {
        column![left_col, lyrics_pane]
            .spacing(18)
            .height(Length::Fill)
            .into()
    };

    column![
        row![
            icon_btn_tip(
                icons::BACK_SVG,
                18.0,
                p.text,
                p,
                s.back,
                Message::CloseNowPlaying,
            ),
            text(s.now_playing)
                .font(DISPLAY_FONT)
                .size(20)
                .color(p.text),
        ]
        .spacing(8)
        .align_y(Vertical::Center),
        body,
    ]
    .spacing(14)
    .height(Length::Fill)
    .into()
}

fn render_stats<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    main_width: f32,
) -> Element<'a, Message> {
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
    .spacing(6)
    .wrap();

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
    .spacing(6)
    .wrap();

    let split_total = (app.stats_yt_ms + app.stats_local_ms).max(1) as f32;
    let yt_ratio = (app.stats_yt_ms as f32 / split_total).clamp(0.0, 1.0);
    let yt_portion = ((yt_ratio * 100.0).round() as u16).clamp(0, 100);
    let local_portion = 100u16.saturating_sub(yt_portion);

    let split_bar: Element<'a, Message> = if app.stats_yt_ms == 0 && app.stats_local_ms == 0 {
        container(space().width(Length::Fill).height(8))
            .width(Length::Fill)
            .style(move |_| container::Style {
                background: Some(Background::Color(p.surface_alt)),
                border: Border {
                    radius: 4.0.into(),
                    ..Default::default()
                },
                ..Default::default()
            })
            .into()
    } else if yt_portion == 100 {
        container(space().width(Length::Fill).height(8))
            .width(Length::Fill)
            .style(move |_| container::Style {
                background: Some(Background::Color(p.accent)),
                border: Border {
                    radius: 4.0.into(),
                    ..Default::default()
                },
                ..Default::default()
            })
            .into()
    } else if yt_portion == 0 {
        container(space().width(Length::Fill).height(8))
            .width(Length::Fill)
            .style(move |_| container::Style {
                background: Some(Background::Color(p.border_strong)),
                border: Border {
                    radius: 4.0.into(),
                    ..Default::default()
                },
                ..Default::default()
            })
            .into()
    } else {
        row![
            container(space().width(Length::Fill).height(8))
                .width(Length::FillPortion(yt_portion))
                .style(move |_| container::Style {
                    background: Some(Background::Color(p.accent)),
                    border: Border {
                        radius: 4.0.into(),
                        ..Default::default()
                    },
                    ..Default::default()
                }),
            container(space().width(Length::Fill).height(8))
                .width(Length::FillPortion(local_portion))
                .style(move |_| container::Style {
                    background: Some(Background::Color(p.border_strong)),
                    border: Border {
                        radius: 4.0.into(),
                        ..Default::default()
                    },
                    ..Default::default()
                }),
        ]
        .spacing(2)
        .width(Length::Fill)
        .into()
    };

    let legend = row![
        container(space().width(8).height(8)).style(move |_| container::Style {
            background: Some(Background::Color(p.accent)),
            border: Border {
                radius: 4.0.into(),
                ..Default::default()
            },
            ..Default::default()
        }),
        text(format!("YouTube {}", format_duration_human(app.stats_yt_ms)))
            .font(MONO_FONT)
            .size(11)
            .color(p.muted),
        space().width(10),
        container(space().width(8).height(8)).style(move |_| container::Style {
            background: Some(Background::Color(p.border_strong)),
            border: Border {
                radius: 4.0.into(),
                ..Default::default()
            },
            ..Default::default()
        }),
        text(format!(
            "Local/Offline {}",
            format_duration_human(app.stats_local_ms)
        ))
        .font(MONO_FONT)
        .size(11)
        .color(p.muted),
    ]
    .spacing(6)
    .align_y(Vertical::Center);

    let hero_info = column![
        text(if app.stats_date_range.is_empty() {
            app.timezone_label().to_string()
        } else {
            format!("{} · {}", app.stats_date_range, app.timezone_label())
        })
        .font(MONO_FONT)
        .size(11)
        .color(p.muted),
        text(format_duration_human(app.stats_total_ms))
            .font(MONO_FONT)
            .size(34)
            .color(p.accent),
        text(format!("{} {}", app.stats_streak_days, s.streak_days))
            .font(BODY_FONT)
            .size(12)
            .color(p.muted),
    ]
    .spacing(4);
    let share_btn = accent_btn(
        if app.card_preview_open {
            s.close
        } else {
            s.share_card
        },
        p,
        Message::ToggleCardPreview,
    );
    let hero_header: Element<'a, Message> = if main_width >= 460.0 {
        row![hero_info, space().width(Length::Fill), share_btn]
            .spacing(16)
            .align_y(Vertical::Center)
            .into()
    } else {
        column![hero_info, share_btn].spacing(12).into()
    };

    let total_card = container(
        column![hero_header, split_bar, legend].spacing(12),
    )
    .padding(20)
    .width(Length::Fill)
    .style(move |_| card_style(p));

    let mut col = column![
        text(s.stats).font(DISPLAY_FONT).size(26).color(p.text),
        period_chips,
        source_chips,
        total_card,
    ]
    .spacing(12);

    if app.card_preview_open {
        let controls = column![
            row![
                chip_btn(
                    "9:16",
                    app.card_format == CardFormat::Story9x16,
                    p,
                    Message::SetCardFormat(CardFormat::Story9x16)
                ),
                chip_btn(
                    "4:5",
                    app.card_format == CardFormat::Portrait4x5,
                    p,
                    Message::SetCardFormat(CardFormat::Portrait4x5)
                ),
                chip_btn(
                    "1:1",
                    app.card_format == CardFormat::Square1x1,
                    p,
                    Message::SetCardFormat(CardFormat::Square1x1)
                ),
                chip_btn(
                    if app.card_top_n == 5 { "Top 5" } else { "Top 3" },
                    false,
                    p,
                    Message::ToggleCardTopN
                ),
            ]
            .spacing(6)
            .wrap(),
            row![
                chip_btn(
                    app.card_backdrop.label(),
                    false,
                    p,
                    Message::CycleCardBackdrop
                ),
                chip_btn("User ID", app.card_show_id, p, Message::ToggleCardShowId),
                chip_btn(
                    s.data_usage,
                    app.card_show_data,
                    p,
                    Message::ToggleCardShowData
                ),
            ]
            .spacing(6)
            .wrap(),
            row![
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
            .spacing(6)
            .wrap(),
            row![
                accent_btn(s.save_png, p, Message::SaveWrappedPreview),
                ghost_btn(s.close, p, Message::ToggleCardPreview),
            ]
            .spacing(8),
        ]
        .spacing(10);

        let preview_box: Element<'a, Message> = if let Some(handle) = app.card_preview_handle.clone() {
            container(
                iced_image::Image::new(handle)
                    .width(Length::Fixed(200.0))
                    .border_radius(10.0),
            )
            .padding(4)
            .style(move |_| card_style_alt(p))
            .into()
        } else {
            container(text(s.loading).font(BODY_FONT).size(12).color(p.muted))
                .width(200)
                .height(200)
                .center_x(200)
                .center_y(200)
                .style(move |_| card_style_alt(p))
                .into()
        };

        let preview_layout: Element<'a, Message> = if main_width >= 560.0 {
            row![controls, preview_box]
                .spacing(18)
                .align_y(Vertical::Center)
                .into()
        } else {
            column![controls, preview_box]
                .spacing(12)
                .align_x(Horizontal::Center)
                .into()
        };

        col = col.push(
            container(preview_layout)
                .padding(16)
                .width(Length::Fill)
                .style(move |_| card_style(p)),
        );
    }

    if app.stats_items.is_empty() {
        col = col.push(empty_state(icons::STATS_SVG, s.no_stats, p));
    } else {
        for (idx, item) in app.stats_items.iter().enumerate() {
            col = col.push(
                button(
                    row![
                        text(format!("{:02}", idx + 1))
                            .font(MONO_FONT)
                            .size(12)
                            .color(p.accent),
                        render_artwork(app, item.artwork_uri.as_deref(), 40.0, 6.0, p),
                        column![
                            text(truncate_chars(&item.title, 36))
                                .font(BODY_FONT)
                                .size(14)
                                .color(p.text),
                            text(truncate_chars(&item.artist, 30))
                                .font(BODY_FONT)
                                .size(12)
                                .color(p.muted),
                        ]
                        .width(Length::Fill)
                        .spacing(2),
                        text(format!(
                            "{}× · {}",
                            item.play_count,
                            format_duration_human(item.total_ms)
                        ))
                        .font(MONO_FONT)
                        .size(12)
                        .color(p.muted),
                    ]
                    .spacing(12)
                    .align_y(Vertical::Center),
                )
                .width(Length::Fill)
                .padding([8, 12])
                .style(move |_t, st| button::Style {
                    background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
                        p.border
                    } else {
                        p.surface_alt
                    })),
                    border: Border {
                        radius: 8.0.into(),
                        ..Default::default()
                    },
                    text_color: p.text,
                    ..Default::default()
                })
                .on_press(Message::PlayTrackById(item.track_id.clone())),
            );
        }
    }

    if !app.stats_top_artists.is_empty() {
        col = col.push(
            text(s.top_artists)
                .font(DISPLAY_SEMIBOLD)
                .size(17)
                .color(p.text),
        );
        let mut arow = row![].spacing(8);
        for (artist, ms, plays) in app.stats_top_artists.iter().take(6) {
            arow = arow.push(
                button(
                    column![
                        text(truncate_chars(artist, 18))
                            .font(DISPLAY_SEMIBOLD)
                            .size(13)
                            .color(p.text),
                        text(format!("{plays}× · {}", format_duration_ms(*ms)))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.muted),
                    ]
                    .spacing(2),
                )
                .padding([10, 14])
                .style(move |_t, st| button::Style {
                    background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
                        p.border
                    } else {
                        p.surface_alt
                    })),
                    border: Border {
                        radius: 8.0.into(),
                        ..Default::default()
                    },
                    text_color: p.text,
                    ..Default::default()
                })
                .on_press(Message::OpenArtist(artist.clone(), None)),
            );
        }
        col = col.push(arow.wrap());
    }

    col = col.push(
        text("Share cards include watermark: sonora.muaraai.com")
            .font(MONO_FONT)
            .size(11)
            .color(p.muted),
    );

    col.into()
}

fn render_ai_control_card<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
) -> Element<'a, Message> {
    let mut body = column![
        row![
            column![
                text("AI & CLI Control (MCP)")
                    .font(DISPLAY_FONT)
                    .size(15)
                    .color(p.text),
                text("Local socket (0600) · sonora ctl / sonora mcp · Off by default")
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.muted),
            ]
            .spacing(2)
            .width(Length::Fill),
            chip_btn(
                if app.ai_control_enabled { s.on } else { s.off },
                app.ai_control_enabled,
                p,
                Message::ToggleAiControl,
            ),
        ]
        .spacing(12)
        .align_y(Vertical::Center),
    ]
    .spacing(8);

    if let Some(err) = &app.ipc_error {
        body = body.push(text(err).font(BODY_FONT).size(12).color(p.warn));
    }

    if app.ai_control_enabled {
        body = body.push(
            text(format!("Socket: {}", crate::ipc::socket_path().display()))
                .font(MONO_FONT)
                .size(11)
                .color(p.accent),
        );
        body = body.push(
            text("CLI: sonora ctl status   ·   MCP: sonora mcp")
                .font(MONO_FONT)
                .size(11)
                .color(p.muted),
        );
    }

    container(body)
        .width(Length::Fill)
        .padding(16)
        .style(move |_| container::Style {
            background: Some(Background::Color(p.surface)),
            border: Border {
                radius: 12.0.into(),
                width: 1.0,
                color: p.border_strong,
            },
            ..Default::default()
        })
        .into()
}

fn render_sync_settings_card<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
) -> Element<'a, Message> {
    let mut body = column![
        row![
            column![
                text("LAN Sync (Wi-Fi)")
                    .font(DISPLAY_FONT)
                    .size(15)
                    .color(p.text),
                text("Pair Android with QR · Encrypted AES-256-GCM · No cloud")
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.muted),
            ]
            .spacing(2)
            .width(Length::Fill),
            chip_btn(
                if app.sync_enabled { s.on } else { s.off },
                app.sync_enabled,
                p,
                Message::ToggleLanSync,
            ),
        ]
        .spacing(12)
        .align_y(Vertical::Center),
    ]
    .spacing(12);

    if let Some(err) = &app.sync_error {
        body = body.push(
            text(err)
                .font(BODY_FONT)
                .size(12)
                .color(p.warn),
        );
    }

    if app.sync_enabled {
        let qr_visible = app.show_sync_qr || app.sync_peers.is_empty();
        if qr_visible {
            if let Some(bundle) = &app.sync_bundle {
                let remaining = (bundle.expires_at - crate::sync::now_secs()).max(0);
                let mins = remaining / 60;
                let secs = remaining % 60;
                let qr_box: Element<'a, Message> = if let Some(handle) = &app.sync_qr_handle {
                    container(
                        iced::widget::image(handle.clone())
                            .width(136)
                            .height(136),
                    )
                    .padding(6)
                    .style(|_| container::Style {
                        background: Some(Background::Color(Color::WHITE)),
                        border: Border {
                            radius: 10.0.into(),
                            ..Default::default()
                        },
                        ..Default::default()
                    })
                    .into()
                } else {
                    container(text("QR").size(12).color(p.muted))
                        .width(136)
                        .height(136)
                        .center_x(136)
                        .center_y(136)
                        .into()
                };

                let mut btn_row = row![
                    ghost_btn("Regenerate QR", p, Message::RegenerateSyncPin),
                    ghost_btn("Copy Link", p, Message::CopySyncUri),
                ]
                .spacing(8);
                if !app.sync_peers.is_empty() {
                    btn_row = btn_row.push(ghost_btn("Hide QR", p, Message::ToggleSyncQr));
                }

                let info = column![
                    text("Scan from Sonora Android")
                        .font(DISPLAY_FONT)
                        .size(14)
                        .color(p.text),
                    text(format!("{}:{}", bundle.ip, bundle.port))
                        .font(MONO_FONT)
                        .size(12)
                        .color(p.muted),
                    text(format!(
                        "PIN fallback: {}  ({mins}:{secs:02})",
                        crate::sync::format_pin_display(&bundle.pin)
                    ))
                    .font(MONO_FONT)
                    .size(12)
                    .color(p.accent),
                    btn_row,
                ]
                .spacing(6);

                body = body.push(
                    row![qr_box, info]
                        .spacing(16)
                        .align_y(Vertical::Center),
                );
            }
        } else {
            body = body.push(
                row![
                    text("Ready for remote control & sync")
                        .font(BODY_FONT)
                        .size(12)
                        .color(p.accent)
                        .width(Length::Fill),
                    ghost_btn("+ Pair Device", p, Message::ToggleSyncQr),
                ]
                .spacing(8)
                .align_y(Vertical::Center),
            );
        }
    }

    if !app.sync_peers.is_empty() {
        body = body.push(
            text("Trusted Devices")
                .font(DISPLAY_FONT)
                .size(13)
                .color(p.muted),
        );
        for peer in &app.sync_peers {
            let pid = peer.peer_id.clone();
            let dev_name = if peer.device_name.is_empty() {
                "Android Device"
            } else {
                peer.device_name.as_str()
            };
            body = body.push(
                row![
                    column![
                        text(dev_name)
                            .font(BODY_FONT)
                            .size(13)
                            .color(p.text),
                        text(format!("{} · {}", peer.platform, peer.snr_id))
                            .font(MONO_FONT)
                            .size(11)
                            .color(p.muted),
                    ]
                    .spacing(1)
                    .width(Length::Fill),
                    ghost_btn("Revoke", p, Message::RevokeSyncPeer(pid)),
                ]
                .spacing(10)
                .align_y(Vertical::Center),
            );
        }
    }

    container(body)
        .width(Length::Fill)
        .padding(16)
        .style(move |_| container::Style {
            background: Some(Background::Color(p.surface)),
            border: Border {
                radius: 12.0.into(),
                color: p.border,
                width: 1.0,
            },
            ..Default::default()
        })
        .into()
}

fn render_settings<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let cache_mb = (app.cache_bytes as f64) / (1024.0 * 1024.0);
    let dl_mb = (app.downloads_bytes as f64) / (1024.0 * 1024.0);
    let general = container(
        column![
            text(s.general)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
            setting_row(
                s.profile_name,
                row![
                    render_artwork(app, app.profile_avatar_uri.as_deref(), 32.0, 16.0, p),
                    ghost_btn(s.avatar, p, Message::PickProfileAvatar),
                    container(styled_input(
                        "Sonora User",
                        &app.profile_name,
                        p,
                        Message::ProfileNameInput,
                        Message::Noop
                    ))
                    .width(160),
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
                s.timezone,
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
                    if app.autoplay_enabled { s.on } else { s.off },
                    app.autoplay_enabled,
                    p,
                    Message::ToggleAutoplay
                ),
                p
            ),
            setting_row(
                s.offline_mode,
                chip_btn(
                    if app.offline_mode { s.on } else { s.off },
                    app.offline_mode,
                    p,
                    Message::ToggleOfflineMode
                ),
                p
            ),
            setting_row(
                "Discord Rich Presence",
                chip_btn(
                    if app.discord_rpc_enabled { s.on } else { s.off },
                    app.discord_rpc_enabled,
                    p,
                    Message::ToggleDiscordRpc
                ),
                p
            ),
            render_sync_settings_card(app, p, s),
            render_ai_control_card(app, p, s),
            setting_row(
                s.cache_size,
                row![
                    text(format!("{cache_mb:.1} MB"))
                        .font(MONO_FONT)
                        .size(13)
                        .color(p.muted),
                    ghost_btn(s.clear_cache, p, Message::RequestClearAction("cache")),
                ]
                .spacing(10)
                .align_y(Vertical::Center)
                .into(),
                p
            ),
            setting_row(
                s.offline_downloads,
                row![
                    text(format!("{dl_mb:.1} MB"))
                        .font(MONO_FONT)
                        .size(13)
                        .color(p.muted),
                    ghost_btn(s.clear_cache, p, Message::RequestClearAction("downloads")),
                ]
                .spacing(10)
                .align_y(Vertical::Center)
                .into(),
                p
            ),
            setting_row(
                s.data_usage,
                row![
                    text(format!(
                        "{:.1} MB",
                        (app.data_usage_bytes as f64) / (1024.0 * 1024.0)
                    ))
                    .font(MONO_FONT)
                    .size(13)
                    .color(p.muted),
                    ghost_btn(s.reset, p, Message::RequestClearAction("data")),
                ]
                .spacing(10)
                .align_y(Vertical::Center)
                .into(),
                p
            ),
            setting_row(
                s.user_id,
                row![
                    text(format!("{} · {}", app.user_hash_id, app.user_number_id))
                        .font(MONO_FONT)
                        .size(12)
                        .color(p.accent),
                    icon_btn_tip(
                        icons::COPY_SVG,
                        14.0,
                        p.muted,
                        p,
                        s.copy_id,
                        Message::CopyUserId,
                    ),
                ]
                .spacing(6)
                .align_y(Vertical::Center)
                .into(),
                p
            ),
        ]
        .spacing(10),
    )
    .padding(18)
    .width(Length::Fill)
    .style(move |_| card_style(p));

    let eq_card = container(render_eq_controls(app, p, s))
        .padding(18)
        .width(Length::Fill)
        .style(move |_| card_style(p));

    let can_export = !app.backup_path.trim().is_empty() && app.backup_passphrase.trim().len() >= 6;
    let can_import = !app.backup_path.trim().is_empty() && !app.backup_passphrase.trim().is_empty();
    let backup_card = container(
        column![
            text(s.backup)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
            text("AES-256-GCM · PBKDF2-HMAC-SHA256 210k")
                .font(MONO_FONT)
                .size(11)
                .color(p.muted),
            styled_input(
                "/path/to/sonora-backup.sonora",
                &app.backup_path,
                p,
                Message::BackupPathInput,
                Message::ExportBackup
            ),
            text_input("Passphrase (min 6 chars for export)", &app.backup_passphrase)
                .secure(true)
                .on_input(Message::BackupPassphraseInput)
                .padding([9, 14])
                .size(13)
                .style(move |_t, st| input_style(p, st)),
            row![
                action_btn_enabled(s.export_backup, can_export, p, Message::ExportBackup),
                action_btn_enabled(s.restore_backup, can_import, p, Message::ImportBackup),
            ]
            .spacing(10)
            .wrap(),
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
                .font(DISPLAY_SEMIBOLD)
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
            ghost_btn(s.browse, p, Message::BrowseFolder),
            accent_btn(s.add_folder, p, Message::AddFolder),
            ghost_btn(s.rescan, p, Message::RescanFolders),
        ]
        .spacing(8)
        .wrap(),
        setting_row(
            s.skip_shorter,
            ghost_btn(
                if app.min_duration_sec == 0 {
                    s.off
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
            s.skip_smaller,
            ghost_btn(
                if app.min_size_kb == 0 {
                    s.off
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
                "Exclude keyword (e.g. Ringtones)",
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
                text(format!("✕ {}", truncate_chars(ex, 40)))
                    .font(MONO_FONT)
                    .size(11)
                    .color(p.warn),
                space().width(Length::Fill),
                icon_btn_tip(
                    icons::CLOSE_SVG,
                    12.0,
                    p.muted,
                    p,
                    s.delete,
                    Message::RemoveExcludedFolder(idx),
                ),
            ]
            .align_y(Vertical::Center),
        );
    }

    for (idx, f) in app.local_folders.iter().enumerate() {
        folders_col = folders_col.push(
            row![
                text(truncate_chars(f, 52))
                    .font(MONO_FONT)
                    .size(12)
                    .color(p.muted),
                space().width(Length::Fill),
                icon_btn_tip(
                    icons::CLOSE_SVG,
                    14.0,
                    p.muted,
                    p,
                    s.delete,
                    Message::RemoveFolder(idx),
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
            text(s.about)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
        ]
        .spacing(10)
        .align_y(Vertical::Center),
        text(format!("Sonora Desktop v{APP_VERSION} · Apache-2.0"))
            .font(BODY_FONT)
            .size(13)
            .color(p.muted),
        text(s.sync_soon).font(MONO_FONT).size(11).color(p.muted),
        row![
            accent_btn(s.check_updates, p, Message::CheckUpdates),
            ghost_btn(s.releases, p, Message::OpenUrl(crate::app::RELEASES_URL)),
            ghost_btn(s.license, p, Message::OpenUrl(crate::app::LICENSE_URL)),
            ghost_btn(s.website, p, Message::OpenUrl(crate::app::WEBSITE_URL)),
            ghost_btn(s.github, p, Message::OpenUrl(crate::app::GITHUB_URL)),
        ]
        .spacing(6)
        .wrap(),
        row![
            ghost_btn(s.report_bug, p, Message::OpenUrl(crate::app::BUG_REPORT_URL)),
            ghost_btn(
                s.request_feature,
                p,
                Message::OpenUrl(crate::app::FEATURE_REQUEST_URL)
            ),
            ghost_btn("Saweria", p, Message::OpenUrl(crate::app::SAWERIA_URL)),
            ghost_btn("SociaBuzz", p, Message::OpenUrl(crate::app::SOCIABUZZ_URL)),
        ]
        .spacing(6)
        .wrap(),
    ]
    .spacing(8);

    if let Some(upd) = app.update_status.as_deref() {
        let mut upd_row = row![text(upd).font(MONO_FONT).size(12).color(p.accent)]
            .spacing(10)
            .align_y(Vertical::Center);
        if app.latest_release_url.is_some() {
            upd_row = upd_row.push(accent_btn(s.releases, p, Message::OpenLatestRelease));
        }
        about_col = about_col.push(upd_row.wrap());
        if let Some(notes) = app.latest_release_notes.as_deref() {
            about_col = about_col.push(
                container(
                    styled_scroll(
                        text(notes).font(BODY_FONT).size(12).color(p.muted),
                        p,
                    )
                    .height(Length::Fixed(110.0)),
                )
                .padding([10, 12])
                .width(Length::Fill)
                .style(move |_| card_style_alt(p)),
            );
        }
    }

    let about_card = container(about_col)
        .padding(18)
        .width(Length::Fill)
        .style(move |_| card_style(p));

    let mut settings_col = column![
        text(s.settings).font(DISPLAY_FONT).size(26).color(p.text),
    ]
    .spacing(14);
    if let Some(kind) = app.confirm_clear_action {
        let prompt = match kind {
            "cache" => "Clear cached stream files?",
            "downloads" => "Clear all offline downloads? Local music stays untouched.",
            _ => "Reset estimated data usage counter?",
        };
        settings_col = settings_col.push(
            container(
                row![
                    text(prompt).font(BODY_FONT).size(13).color(p.text),
                    space().width(Length::Fill),
                    accent_btn(s.confirm, p, Message::ConfirmClearAction),
                    ghost_btn(s.cancel, p, Message::CancelClearAction),
                ]
                .spacing(8)
                .align_y(Vertical::Center),
            )
            .padding([10, 14])
            .width(Length::Fill)
            .style(move |_| card_style_alt(p)),
        );
    }
    settings_col
        .push(general)
        .push(eq_card)
        .push(backup_card)
        .push(folders_card)
        .push(about_card)
        .into()
}

fn render_eq_controls<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let mut eq_preset_row = row![].spacing(6);
    for preset in EqPreset::ALL {
        eq_preset_row = eq_preset_row.push(chip_btn(
            preset.label(),
            app.eq.preset == preset,
            p,
            Message::SelectEqPreset(preset),
        ));
    }
    let enabled = app.eq.enabled;
    let mut eq_bands_col = column![].spacing(8);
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
                    .width(Length::Fill)
                    .style(move |_t, st| eq_slider_style(p, enabled, st)),
                text(format!("{:+.1} dB", db))
                    .font(MONO_FONT)
                    .size(11)
                    .color(if enabled { p.accent } else { p.muted })
                    .width(62),
            ]
            .spacing(10)
            .align_y(Vertical::Center),
        );
    }

    column![
        row![
            icons::tinted(icons::EQ_SVG, 18.0, p.accent),
            text(s.equalizer)
                .font(DISPLAY_SEMIBOLD)
                .size(16)
                .color(p.text),
            space().width(Length::Fill),
            chip_btn(
                if enabled { s.on } else { s.off },
                enabled,
                p,
                Message::ToggleEqEnabled
            ),
        ]
        .spacing(8)
        .align_y(Vertical::Center),
        eq_preset_row.wrap(),
        eq_bands_col,
    ]
    .spacing(10)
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
        icon_btn_tip(
            icons::CLOSE_SVG,
            14.0,
            p.muted,
            p,
            s.close,
            Message::TogglePanel(RightPanel::None),
        ),
    ]
    .spacing(6)
    .align_y(Vertical::Center);

    let mut content = column![].spacing(8);
    if app.right_panel == RightPanel::Queue {
        if app.queue.items.is_empty() {
            content = content.push(empty_state(icons::QUEUE_SVG, s.empty_queue, p));
        } else {
            let mut action_bar = row![
                text(format!("{} {}", app.queue.items.len(), s.tracks_label))
                    .font(MONO_FONT)
                    .size(11)
                    .color(p.muted),
                space().width(Length::Fill),
                ghost_btn(s.clear, p, Message::ClearQueue),
            ]
            .spacing(6)
            .align_y(Vertical::Center);
            if app.last_removed_queue.is_some() {
                action_bar = action_bar.push(chip_btn(s.undo, true, p, Message::UndoQueueRemove));
            }
            content = content.push(action_bar);
            let qlen = app.queue.items.len();
            let cur_idx = app.queue.current_index;
            let mut printed_up_next = false;
            for (idx, t) in app.queue.items.iter().enumerate() {
                let is_cur = cur_idx == Some(idx);
                if is_cur {
                    content = content.push(
                        text(s.now_playing.to_ascii_uppercase())
                            .font(MONO_FONT)
                            .size(10)
                            .color(p.accent),
                    );
                } else if !printed_up_next && cur_idx.map(|c| idx > c).unwrap_or(true) {
                    printed_up_next = true;
                    content = content.push(
                        text("UP NEXT")
                            .font(MONO_FONT)
                            .size(10)
                            .color(p.muted),
                    );
                }
                let target_rep = app.queue.repeat_targets.get(idx).copied().unwrap_or(1);
                let row_el = container(
                    row![
                        render_artwork(app, t.artwork_uri.as_deref(), 36.0, 5.0, p),
                        button(
                            column![
                                text(truncate_chars(&t.title, 18))
                                    .font(BODY_FONT)
                                    .size(12)
                                    .color(if is_cur { p.accent } else { p.text }),
                                text(format!(
                                    "{}{}",
                                    truncate_chars(&t.artist, 15),
                                    if target_rep > 1 {
                                        format!(" · {target_rep}×")
                                    } else {
                                        String::new()
                                    }
                                ))
                                .font(BODY_FONT)
                                .size(11)
                                .color(p.muted),
                            ]
                            .spacing(1),
                        )
                        .width(Length::Fill)
                        .style(transparent_btn)
                        .on_press(Message::JumpToQueueIndex(idx)),
                        maybe_icon_btn(
                            icons::UP_SVG,
                            idx > 0,
                            p,
                            Message::MoveQueueItem(idx, idx.saturating_sub(1)),
                        ),
                        maybe_icon_btn(
                            icons::DOWN_SVG,
                            idx + 1 < qlen,
                            p,
                            Message::MoveQueueItem(idx, (idx + 1).min(qlen - 1)),
                        ),
                        icon_btn_tip(
                            icons::CLOSE_SVG,
                            11.0,
                            p.muted,
                            p,
                            s.delete,
                            Message::RemoveFromQueue(idx),
                        ),
                    ]
                    .spacing(4)
                    .align_y(Vertical::Center),
                )
                .padding([4, 6])
                .style(move |_| row_bg_style(p, is_cur));
                content = content.push(row_el);
            }
        }
    } else if app.lyrics_loading {
        content = content.push(text(s.loading).font(BODY_FONT).size(13).color(p.muted));
    } else if app.lyrics_lines.is_empty() {
        content = content.push(empty_state(icons::LYRICS_SVG, s.no_lyrics, p));
    } else {
        if app.lyrics_has_romanizable {
            content = content.push(chip_btn(
                "Rom",
                app.romanize_lyrics,
                p,
                Message::ToggleRomanizeLyrics,
            ));
        }
        let active_idx = app.active_lyric_index();
        for (idx, line) in app.lyrics_lines.iter().enumerate() {
            let is_active = active_idx == Some(idx);
            let main_txt = text(&line.text)
                .font(if is_active { DISPLAY_FONT } else { BODY_FONT })
                .size(if is_active { 16 } else { 13 })
                .color(if is_active { p.accent } else { p.muted });
            let line_el: Element<'a, Message> = if app.romanize_lyrics {
                if let Some(rom) = app.lyrics_romanized.get(idx).and_then(|r| r.as_deref()) {
                    column![
                        main_txt,
                        text(rom)
                            .font(MONO_FONT)
                            .size(10)
                            .color(Color { a: 0.78, ..p.muted }),
                    ]
                    .spacing(1)
                    .into()
                } else {
                    main_txt.into()
                }
            } else {
                main_txt.into()
            };
            if let Some(ts) = line.time_ms {
                content = content.push(
                    button(line_el)
                        .width(Length::Fill)
                        .padding([4, 6])
                        .style(move |_t, st| ghost_style(p, st))
                        .on_press(Message::SeekToMs(ts)),
                );
            } else {
                content = content.push(container(line_el).padding([4, 6]));
            }
        }
    }

    container(
        column![
            tabs,
            styled_scroll(content, p)
                .id(iced::widget::Id::new("sonora-right-panel-scroll"))
                .height(Length::Fill),
        ]
        .spacing(12)
        .padding(14),
    )
    .width(292)
    .height(Length::Fill)
    .style(move |_| panel_style(p))
    .into()
}

fn render_player_bar<'a>(
    app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
    compact: bool,
    hide_right_panel: bool,
) -> Element<'a, Message> {
    let cur = app.queue.current();
    let title = truncate_chars(
        cur.map(|t| t.title.as_str()).unwrap_or(if compact {
            "No track"
        } else {
            s.nothing_playing
        }),
        if compact { 12 } else { 24 },
    );
    let artist = if app.is_loading_stream {
        s.loading.to_string()
    } else {
        truncate_chars(
            cur.map(|t| t.artist.as_str()).unwrap_or("Sonora"),
            if compact { 12 } else { 22 },
        )
    };

    let mut left_row = row![
        button(
            row![
                render_artwork(app, cur.and_then(|t| t.artwork_uri.as_deref()), 48.0, 6.0, p),
                column![
                    text(title)
                        .font(DISPLAY_SEMIBOLD)
                        .size(13)
                        .color(p.text)
                        .wrapping(text::Wrapping::None),
                    text(artist)
                        .font(BODY_FONT)
                        .size(11)
                        .color(p.muted)
                        .wrapping(text::Wrapping::None),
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
            left_row = left_row.push(icon_btn_tip(
                if track.is_liked {
                    icons::HEART_FILLED_SVG
                } else {
                    icons::HEART_SVG
                },
                16.0,
                if track.is_liked { p.accent } else { p.muted },
                p,
                s.liked,
                Message::ToggleLike(track.clone()),
            ));
        }
    }
    let left = container(left_row)
        .width(Length::FillPortion(if compact { 3 } else { 3 }))
        .align_x(Horizontal::Left);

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
    .style(move |_t, st| button::Style {
        background: Some(Background::Color(match st {
            button::Status::Hovered => p.accent_pressed,
            button::Status::Pressed => p.accent_pressed,
            _ => p.accent,
        })),
        text_color: p.accent_ink,
        border: Border {
            radius: 19.0.into(),
            ..Default::default()
        },
        ..Default::default()
    })
    .on_press(Message::TogglePlayPause);

    let mut transport = row![].spacing(6).align_y(Vertical::Center);
    if !compact {
        transport = transport.push(icon_btn_tip(
            icons::SHUFFLE_SVG,
            16.0,
            if app.queue.shuffle { p.accent } else { p.muted },
            p,
            s.shuffle,
            Message::ToggleShuffle,
        ));
    }
    transport = transport
        .push(icon_btn_tip(
            icons::PREV_SVG,
            18.0,
            p.text,
            p,
            "Previous",
            Message::SkipPrevious,
        ))
        .push(play_circle)
        .push(icon_btn_tip(
            icons::NEXT_SVG,
            18.0,
            p.text,
            p,
            "Next",
            Message::SkipNext,
        ));
    if !compact {
        let rep_icon = if app.queue.repeat_mode == RepeatMode::One {
            icons::REPEAT_ONE_SVG
        } else {
            icons::REPEAT_SVG
        };
        let rep_color = if app.queue.repeat_mode == RepeatMode::Off {
            p.muted
        } else {
            p.accent
        };
        transport = transport.push(icon_btn_tip(
            rep_icon,
            16.0,
            rep_color,
            p,
            "Repeat",
            Message::CycleRepeat,
        ));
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
        .width(Length::FillPortion(5));

    let vol_icon = if app.muted || app.volume <= 0.01 {
        icons::VOLUME_MUTED_SVG
    } else if app.volume < 0.5 {
        icons::VOLUME_LOW_SVG
    } else {
        icons::VOLUME_SVG
    };

    let mut right_row = row![
        icon_btn_tip(
            icons::LYRICS_SVG,
            17.0,
            if app.right_panel == RightPanel::Lyrics || app.tab == NavTab::NowPlaying {
                p.accent
            } else {
                p.muted
            },
            p,
            s.lyrics,
            if hide_right_panel {
                Message::OpenNowPlaying
            } else {
                Message::TogglePanel(RightPanel::Lyrics)
            },
        ),
        icon_btn_tip(
            icons::QUEUE_SVG,
            17.0,
            if app.right_panel == RightPanel::Queue && !hide_right_panel {
                p.accent
            } else {
                p.muted
            },
            p,
            s.queue,
            if hide_right_panel {
                Message::OpenNowPlaying
            } else {
                Message::TogglePanel(RightPanel::Queue)
            },
        ),
        icon_btn_tip(
            icons::EQ_SVG,
            16.0,
            if app.eq.enabled || app.eq_modal_open {
                p.accent
            } else {
                p.muted
            },
            p,
            s.equalizer,
            Message::ToggleEqModal,
        ),
        icon_btn_tip(
            icons::EXPAND_SVG,
            15.0,
            p.muted,
            p,
            s.now_playing,
            Message::OpenNowPlaying,
        ),
    ]
    .spacing(4)
    .align_y(Vertical::Center);

    if !compact {
        right_row = right_row
            .push(icon_btn_tip(
                vol_icon,
                16.0,
                if app.muted { p.warn } else { p.muted },
                p,
                if app.muted { s.unmute } else { s.mute },
                Message::ToggleMute,
            ))
            .push(
                slider(0.0..=1.0, app.volume, Message::VolumeChanged)
                    .width(82)
                    .style(move |_t, st| thin_slider_style(p, st)),
            );
    }

    let right = container(right_row)
        .width(Length::FillPortion(3))
        .align_x(Horizontal::Right);

    // Top-only hairline divider matching Spotify Desktop / Android MiniPlayer
    column![
        container(space().width(Length::Fill).height(1)).style(move |_| container::Style {
            background: Some(Background::Color(p.border)),
            ..Default::default()
        }),
        container(
            row![left, center, right]
                .spacing(12)
                .align_y(Vertical::Center),
        )
        .width(Length::Fill)
        .padding([10, 14])
        .style(move |_| container::Style {
            background: Some(Background::Color(p.bg)),
            ..Default::default()
        }),
    ]
    .into()
}

fn render_track_header<'a>(p: Palette, s: &Strings, show_source: bool) -> Element<'a, Message> {
    let mut r = row![
        text("#")
            .font(MONO_FONT)
            .size(11)
            .color(p.muted)
            .width(26),
        text(s.col_title)
            .font(MONO_FONT)
            .size(11)
            .color(p.muted)
            .width(Length::Fill),
    ]
    .spacing(10)
    .align_y(Vertical::Center);
    if show_source {
        r = r.push(
            text(s.col_source)
                .font(MONO_FONT)
                .size(11)
                .color(p.muted)
                .width(74),
        );
    }
    r = r
        .push(
            text(s.col_duration)
                .font(MONO_FONT)
                .size(11)
                .color(p.muted)
                .width(44),
        )
        .push(space().width(96));

    column![
        container(r).padding([4, 10]),
        container(space().width(Length::Fill).height(1)).style(move |_| container::Style {
            background: Some(Background::Color(p.border)),
            ..Default::default()
        }),
    ]
    .spacing(2)
    .into()
}

fn render_track_row<'a>(
    app: &'a SonoraApp,
    track: &'a Track,
    source: QueueSource,
    queue_idx: usize,
    display_idx: usize,
    p: Palette,
    s: &Strings,
    main_width: f32,
) -> Element<'a, Message> {
    let is_active = app.queue.current().map(|c| c.id == track.id).unwrap_or(false);
    let show_source = main_width >= 560.0;
    let in_select = app.tab == NavTab::Library && app.select_mode;
    let is_selected = in_select && app.selected_track_ids.contains(&track.id);

    let play_msg = if in_select {
        Message::ToggleSelectTrack(track.id.clone())
    } else {
        Message::PlayFromContext {
            source,
            index: queue_idx,
        }
    };

    let lead: Element<'a, Message> = if in_select {
        container(icons::tinted(
            if is_selected {
                icons::CHECK_SVG
            } else {
                icons::PLUS_SVG
            },
            14.0,
            if is_selected { p.accent } else { p.muted },
        ))
        .width(26)
        .center_x(26)
        .into()
    } else if is_active && app.is_playing {
        container(eq_bars(app, p.accent))
            .width(26)
            .center_x(26)
            .into()
    } else {
        text(format!("{:02}", display_idx + 1))
            .font(MONO_FONT)
            .size(11)
            .color(if is_active { p.accent } else { p.muted })
            .width(26)
            .into()
    };

    let max_chars = ((main_width - if show_source { 310.0 } else { 220.0 }).max(100.0) / 7.4) as usize;

    let mut inner = row![
        lead,
        render_artwork(app, track.artwork_uri.as_deref(), 40.0, 5.0, p),
        column![
            text(truncate_chars(&track.title, max_chars))
                .font(BODY_FONT)
                .size(14)
                .color(if is_active { p.accent } else { p.text }),
            text(truncate_chars(&track.artist, max_chars))
                .font(BODY_FONT)
                .size(12)
                .color(p.muted),
        ]
        .width(Length::Fill)
        .spacing(1),
    ]
    .spacing(10)
    .align_y(Vertical::Center);

    if show_source {
        inner = inner.push(
            text(track.source.label())
                .font(MONO_FONT)
                .size(11)
                .color(p.muted)
                .width(74),
        );
    }

    inner = inner
        .push(
            text(format_duration_ms(track.duration_ms))
                .font(MONO_FONT)
                .size(12)
                .color(p.muted)
                .width(44),
        )
        .push(
            row![
                icon_btn_tip(
                    if track.is_liked {
                        icons::HEART_FILLED_SVG
                    } else {
                        icons::HEART_SVG
                    },
                    15.0,
                    if track.is_liked { p.accent } else { p.muted },
                    p,
                    s.liked,
                    Message::ToggleLike(track.clone()),
                ),
                icon_btn_tip(
                    icons::MORE_SVG,
                    16.0,
                    p.muted,
                    p,
                    s.more_actions,
                    Message::OpenTrackMenu(Some(track.clone())),
                ),
            ]
            .spacing(4)
            .width(96)
            .align_y(Vertical::Center),
        );

    let row_btn = button(inner)
        .width(Length::Fill)
        .padding([6, 10])
        .style(move |_t, st| button::Style {
            background: Some(Background::Color(if is_active || is_selected {
                p.surface_alt
            } else if matches!(st, button::Status::Hovered) {
                p.surface_alt
            } else {
                Color::TRANSPARENT
            })),
            border: Border {
                radius: 6.0.into(),
                color: if is_selected {
                    p.accent
                } else {
                    Color::TRANSPARENT
                },
                width: if is_selected { 1.0 } else { 0.0 },
            },
            text_color: p.text,
            ..Default::default()
        })
        .on_press(play_msg);
    mouse_area(row_btn)
        .on_right_press(Message::OpenTrackMenu(Some(track.clone())))
        .into()
}

fn render_track_menu_modal<'a>(
    app: &'a SonoraApp,
    track: Track,
    p: Palette,
    s: &Strings,
) -> Element<'a, Message> {
    let mut col = column![
        row![
            render_artwork(app, track.artwork_uri.as_deref(), 44.0, 6.0, p),
            column![
                text(truncate_chars(&track.title, 34))
                    .font(DISPLAY_SEMIBOLD)
                    .size(15)
                    .color(p.text),
                text(truncate_chars(&track.artist, 34))
                    .font(BODY_FONT)
                    .size(12)
                    .color(p.muted),
            ]
            .width(Length::Fill)
            .spacing(1),
            icon_btn_tip(
                icons::CLOSE_SVG,
                14.0,
                p.muted,
                p,
                s.close,
                Message::CloseModals,
            ),
        ]
        .spacing(10)
        .align_y(Vertical::Center),
        container(space().width(Length::Fill).height(1)).style(move |_| container::Style {
            background: Some(Background::Color(p.border)),
            ..Default::default()
        }),
        menu_item(
            if track.is_liked {
                icons::HEART_FILLED_SVG
            } else {
                icons::HEART_SVG
            },
            s.liked,
            if track.is_liked { p.accent } else { p.text },
            p,
            Message::ToggleLike(track.clone()),
        ),
        menu_item(
            icons::NEXT_SVG,
            s.play_next,
            p.text,
            p,
            Message::PlayNext(track.clone()),
        ),
        menu_item(
            icons::PLUS_SVG,
            s.add_to_queue,
            p.text,
            p,
            Message::AddToQueue(track.clone()),
        ),
        menu_item(
            icons::LIST_PLUS_SVG,
            s.add_to_playlist,
            p.text,
            p,
            Message::OpenPlaylistPicker(Some(track.clone())),
        ),
        menu_item(
            icons::MUSIC_NOTE_SVG,
            s.view_artist,
            p.text,
            p,
            Message::OpenArtist(
                track.artist.replace(" - Topic", "").trim().to_string(),
                track.artwork_uri.clone(),
            ),
        ),
    ]
    .spacing(4);

    if track.source == TrackSource::YouTube && !app.downloaded_ids.contains(&track.id) {
        col = col.push(menu_item(
            icons::DOWNLOAD_SVG,
            s.download_offline,
            p.text,
            p,
            Message::DownloadTrackOffline(track.clone()),
        ));
    }

    if app.tab == NavTab::Library {
        if app.library_filter == LibraryFilter::Downloads {
            col = col.push(menu_item(
                icons::TRASH_SVG,
                s.delete,
                p.warn,
                p,
                Message::RemoveSingleDownload(track.id),
            ));
        } else {
            col = col
                .push(menu_item(
                    icons::EDIT_SVG,
                    s.edit_track,
                    p.text,
                    p,
                    Message::OpenEditTrack(Some(track.clone())),
                ))
                .push(menu_item(
                    icons::TRASH_SVG,
                    s.delete,
                    p.warn,
                    p,
                    Message::DeleteLibraryTrack(track.id),
                ));
        }
    }

    container(styled_scroll(col, p).height(Length::Shrink))
        .width(360)
        .max_height(520.0)
        .padding(18)
        .style(move |_| modal_style(p))
        .into()
}

fn render_playlist_picker_modal<'a>(
    app: &'a SonoraApp,
    target: Track,
    p: Palette,
    s: &Strings,
) -> Element<'a, Message> {
    let mut col = column![
        row![
            text(format!("{} — {}", s.add_to_playlist, truncate_chars(&target.title, 24)))
                .font(DISPLAY_SEMIBOLD)
                .size(15)
                .color(p.text),
            space().width(Length::Fill),
            icon_btn_tip(
                icons::CLOSE_SVG,
                14.0,
                p.muted,
                p,
                s.close,
                Message::CloseModals,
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
    .spacing(12);

    if app.playlists.is_empty() {
        col = col.push(text(s.no_playlists).font(BODY_FONT).size(12).color(p.muted));
    } else {
        let mut chips = row![].spacing(6);
        for pl in &app.playlists {
            chips = chips.push(chip_btn(
                truncate_chars(&pl.name, 22),
                false,
                p,
                Message::AddTrackToPlaylist(pl.id, target.clone()),
            ));
        }
        col = col.push(
            styled_scroll(chips.wrap(), p).height(Length::Shrink),
        );
    }

    container(col)
        .width(420)
        .max_height(520.0)
        .padding(20)
        .style(move |_| modal_style(p))
        .into()
}

fn render_whats_new_modal<'a>(
    _app: &'a SonoraApp,
    p: Palette,
    s: &Strings,
) -> Element<'a, Message> {
    let changelog_url = if matches!(s.home, "Beranda") {
        "https://github.com/MuaraAI/Sonora/blob/main/CHANGELOG_ID.md"
    } else {
        "https://github.com/MuaraAI/Sonora/blob/main/CHANGELOG.md"
    };
    let col = column![
        row![
            text(format!("{} v{}", s.whats_new_title, APP_VERSION))
                .font(DISPLAY_FONT)
                .size(18)
                .color(p.text),
            space().width(Length::Fill),
            icon_btn_tip(
                icons::CLOSE_SVG,
                14.0,
                p.muted,
                p,
                s.close,
                Message::DismissWhatsNew,
            ),
        ]
        .align_y(Vertical::Center),
        styled_scroll(
            text(s.whats_new_notes)
                .font(BODY_FONT)
                .size(13)
                .color(p.text),
            p,
        )
        .height(Length::Shrink),
        row![
            ghost_btn(s.changelog, p, Message::OpenUrl(changelog_url)),
            space().width(Length::Fill),
            accent_btn(s.got_it, p, Message::DismissWhatsNew),
        ]
        .spacing(8)
        .align_y(Vertical::Center),
    ]
    .spacing(14);
    container(col)
        .width(440)
        .max_height(460.0)
        .padding(22)
        .style(move |_| modal_style(p))
        .into()
}

fn render_update_modal<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let tag_label = app
        .update_tag
        .as_deref()
        .map(|t| format!("{} {t}", s.update_available))
        .unwrap_or_else(|| s.update_available.to_string());
    let notes = app
        .latest_release_notes
        .as_deref()
        .filter(|n| !n.trim().is_empty())
        .unwrap_or(s.update_fallback_notes);
    let col = column![
        row![
            text(tag_label)
                .font(DISPLAY_FONT)
                .size(18)
                .color(p.text),
            space().width(Length::Fill),
            icon_btn_tip(
                icons::CLOSE_SVG,
                14.0,
                p.muted,
                p,
                s.close,
                Message::DismissUpdateModal,
            ),
        ]
        .align_y(Vertical::Center),
        text(format!("v{APP_VERSION} → {}", app.update_tag.as_deref().unwrap_or("")))
            .font(BODY_FONT)
            .size(12)
            .color(p.muted),
        styled_scroll(
            text(notes).font(BODY_FONT).size(13).color(p.text),
            p,
        )
        .height(Length::Shrink),
        row![
            ghost_btn(s.later, p, Message::DismissUpdateModal),
            space().width(Length::Fill),
            accent_btn(s.download_update, p, Message::OpenLatestRelease),
        ]
        .spacing(8)
        .align_y(Vertical::Center),
    ]
    .spacing(12);
    container(col)
        .width(440)
        .max_height(460.0)
        .padding(22)
        .style(move |_| modal_style(p))
        .into()
}

fn render_import_modal<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    let url_row = row![
        styled_input(
            s.import_url_placeholder,
            &app.import_url_input,
            p,
            Message::ImportUrlInput,
            Message::ImportFromUrl,
        ),
        action_btn_enabled(
            if app.is_importing {
                s.importing
            } else {
                s.import_playlist
            },
            !app.is_importing && !app.import_url_input.trim().is_empty(),
            p,
            Message::ImportFromUrl,
        ),
    ]
    .spacing(8)
    .align_y(Vertical::Center);

    let col = column![
        row![
            text(s.import_playlist)
                .font(DISPLAY_FONT)
                .size(18)
                .color(p.text),
            space().width(Length::Fill),
            icon_btn_tip(
                icons::CLOSE_SVG,
                14.0,
                p.muted,
                p,
                s.close,
                Message::CloseImportModal,
            ),
        ]
        .align_y(Vertical::Center),
        text(s.import_hint)
            .font(BODY_FONT)
            .size(12)
            .color(p.muted),
        url_row,
        row![
            action_btn_enabled(
                s.import_file_btn,
                !app.is_importing,
                p,
                Message::PickImportFile,
            ),
        ],
        row![
            space().width(Length::Fill),
            ghost_btn(s.close, p, Message::CloseImportModal),
        ],
    ]
    .spacing(12);
    container(col)
        .width(460)
        .max_height(380.0)
        .padding(22)
        .style(move |_| modal_style(p))
        .into()
}

fn render_edit_track_modal<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    container(
        column![
            row![
                text(s.edit_track)
                    .font(DISPLAY_SEMIBOLD)
                    .size(16)
                    .color(p.text),
                space().width(Length::Fill),
                icon_btn_tip(
                    icons::CLOSE_SVG,
                    14.0,
                    p.muted,
                    p,
                    s.close,
                    Message::CloseModals,
                ),
            ]
            .align_y(Vertical::Center),
            styled_input(
                "Title",
                &app.edit_title,
                p,
                Message::EditTitleInput,
                Message::SaveEditTrack
            ),
            styled_input(
                "Artist",
                &app.edit_artist,
                p,
                Message::EditArtistInput,
                Message::SaveEditTrack
            ),
            styled_input(
                "Album",
                &app.edit_album,
                p,
                Message::EditAlbumInput,
                Message::SaveEditTrack
            ),
            row![
                ghost_btn("Cover 1:1…", p, Message::PickTrackCover),
                space().width(Length::Fill),
                ghost_btn(s.cancel, p, Message::CloseModals),
                accent_btn(s.save, p, Message::SaveEditTrack),
            ]
            .spacing(8)
            .align_y(Vertical::Center),
        ]
        .spacing(10),
    )
    .width(420)
    .padding(20)
    .style(move |_| modal_style(p))
    .into()
}

fn render_eq_modal<'a>(app: &'a SonoraApp, p: Palette, s: &Strings) -> Element<'a, Message> {
    container(
        styled_scroll(
            column![
                render_eq_controls(app, p, s),
                row![
                    space().width(Length::Fill),
                    accent_btn(s.done, p, Message::CloseModals),
                ],
            ]
            .spacing(14),
            p,
        )
        .height(Length::Shrink),
    )
    .width(460)
    .max_height(520.0)
    .padding(22)
    .style(move |_| modal_style(p))
    .into()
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
        return container(column![
            row![
                render_artwork(app, Some(&artworks[0]), half, 2.0, p),
                render_artwork(app, Some(&artworks[1]), half, 2.0, p),
            ],
            row![
                render_artwork(app, Some(&artworks[2]), half, 2.0, p),
                render_artwork(app, Some(&artworks[3]), half, 2.0, p),
            ],
        ])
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

fn shortcut_card<'a>(
    icon: &'static [u8],
    title: &'static str,
    subtitle: String,
    p: Palette,
    msg: Message,
) -> Element<'a, Message> {
    button(
        row![
            icons::tinted(icon, 22.0, p.accent),
            column![
                text(title).font(DISPLAY_SEMIBOLD).size(14).color(p.text),
                text(subtitle).font(MONO_FONT).size(11).color(p.muted),
            ]
            .spacing(2),
        ]
        .spacing(12)
        .align_y(Vertical::Center),
    )
    .width(Length::Fill)
    .padding([14, 16])
    .style(move |_t, st| button::Style {
        background: Some(Background::Color(if matches!(st, button::Status::Hovered) {
            p.surface_hover
        } else {
            p.surface_alt
        })),
        border: Border {
            radius: 10.0.into(),
            color: p.border,
            width: 1.0,
        },
        text_color: p.text,
        ..Default::default()
    })
    .on_press(msg)
    .into()
}

fn empty_state<'a>(icon: &'static [u8], label: &'static str, p: Palette) -> Element<'a, Message> {
    container(
        column![
            icons::tinted(icon, 28.0, p.muted),
            text(label).font(BODY_FONT).size(13).color(p.muted),
        ]
        .spacing(10)
        .align_x(Horizontal::Center),
    )
    .width(Length::Fill)
    .padding(32)
    .center_x(Length::Fill)
    .style(move |_| card_style_alt(p))
    .into()
}

fn menu_item(
    icon: &'static [u8],
    label: &'static str,
    fg: Color,
    p: Palette,
    msg: Message,
) -> Element<'static, Message> {
    button(
        row![
            icons::tinted(icon, 16.0, fg),
            text(label).font(BODY_FONT).size(13).color(fg),
        ]
        .spacing(12)
        .align_y(Vertical::Center),
    )
    .width(Length::Fill)
    .padding([9, 10])
    .style(move |_t, st| ghost_style(p, st))
    .on_press(msg)
    .into()
}

fn nav_circle_btn(
    icon: &'static [u8],
    enabled: bool,
    p: Palette,
    label: &'static str,
    msg: Message,
) -> Element<'static, Message> {
    let fg = if enabled { p.text } else { p.border_strong };
    let b = button(
        container(icons::tinted(icon, 16.0, fg))
            .width(30)
            .height(30)
            .center_x(30)
            .center_y(30),
    )
    .padding(0)
    .style(move |_t, st| button::Style {
        background: Some(Background::Color(
            if enabled && matches!(st, button::Status::Hovered) {
                p.surface_alt
            } else {
                p.bg
            },
        )),
        border: Border {
            radius: 15.0.into(),
            ..Default::default()
        },
        text_color: fg,
        ..Default::default()
    });
    let el: Element<'static, Message> = if enabled {
        b.on_press(msg).into()
    } else {
        b.into()
    };
    tip(el, label, p, tooltip::Position::Bottom)
}

fn maybe_icon_btn(
    icon: &'static [u8],
    enabled: bool,
    p: Palette,
    msg: Message,
) -> Element<'static, Message> {
    if !enabled {
        return container(icons::tinted(icon, 12.0, p.border))
            .padding([6, 6])
            .into();
    }
    icon_btn(icon, 12.0, p.muted, p, msg)
}

fn input_style(p: Palette, status: text_input::Status) -> text_input::Style {
    let border_color = match status {
        text_input::Status::Focused { .. } => p.accent,
        text_input::Status::Hovered => p.muted,
        _ => p.border_strong,
    };
    text_input::Style {
        background: Background::Color(p.bg),
        border: Border {
            radius: 10.0.into(),
            color: border_color,
            width: 1.0,
        },
        icon: p.muted,
        placeholder: p.muted,
        value: p.text,
        selection: p.accent,
    }
}

fn styled_input<'a>(
    placeholder: &'a str,
    value: &'a str,
    p: Palette,
    on_input: fn(String) -> Message,
    on_submit: Message,
) -> text_input::TextInput<'a, Message> {
    text_input(placeholder, value)
        .on_input(on_input)
        .on_submit(on_submit)
        .padding([9, 14])
        .size(13)
        .style(move |_t, st| input_style(p, st))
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

fn panel_style(p: Palette) -> container::Style {
    container::Style {
        background: Some(Background::Color(p.surface)),
        border: Border {
            radius: 10.0.into(),
            color: p.border,
            width: 1.0,
        },
        ..Default::default()
    }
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

fn modal_style(p: Palette) -> container::Style {
    container::Style {
        background: Some(Background::Color(p.surface)),
        border: Border {
            radius: 14.0.into(),
            color: p.border_strong,
            width: 1.0,
        },
        ..Default::default()
    }
}

fn row_bg_style(p: Palette, active: bool) -> container::Style {
    container::Style {
        background: Some(Background::Color(if active {
            p.surface_alt
        } else {
            Color::TRANSPARENT
        })),
        border: Border {
            radius: 6.0.into(),
            ..Default::default()
        },
        ..Default::default()
    }
}

fn ghost_style(p: Palette, status: button::Status) -> button::Style {
    let hover = matches!(status, button::Status::Hovered | button::Status::Pressed);
    button::Style {
        background: Some(Background::Color(if hover {
            p.surface_alt
        } else {
            Color::TRANSPARENT
        })),
        text_color: if hover { p.text } else { p.muted },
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

fn styled_scroll<'a>(
    content: impl Into<Element<'a, Message>>,
    p: Palette,
) -> scrollable::Scrollable<'a, Message> {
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
                        background: Background::Color(if hover { p.muted } else { p.border_strong }),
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
                        background: Background::Color(p.border_strong),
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
                Background::Color(p.border),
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

fn eq_slider_style(p: Palette, enabled: bool, status: slider::Status) -> slider::Style {
    let active = matches!(status, slider::Status::Hovered | slider::Status::Dragged);
    let fill = if enabled { p.accent } else { p.border_strong };
    slider::Style {
        rail: slider::Rail {
            backgrounds: (
                Background::Color(fill),
                Background::Color(p.border),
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
            background: Background::Color(if active && enabled { p.text } else { fill }),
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
            .style(move |_| modal_style(p)),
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

fn icon_btn_tip(
    icon_bytes: &'static [u8],
    size: f32,
    color: Color,
    p: Palette,
    label: &'static str,
    msg: Message,
) -> Element<'static, Message> {
    tip(icon_btn(icon_bytes, size, color, p, msg), label, p, tooltip::Position::Top)
}

fn ghost_btn<'a>(label: &'a str, p: Palette, msg: Message) -> Element<'a, Message> {
    button(text(label).font(BODY_FONT).size(12).wrapping(text::Wrapping::None))
        .padding([6, 10])
        .style(move |_t, st| ghost_style(p, st))
        .on_press(msg)
        .into()
}

fn accent_btn<'a>(label: &'a str, p: Palette, msg: Message) -> Element<'a, Message> {
    button(
        text(label)
            .font(DISPLAY_SEMIBOLD)
            .size(12)
            .wrapping(text::Wrapping::None),
    )
    .padding([7, 16])
    .style(move |_t, st| button::Style {
        background: Some(Background::Color(match st {
            button::Status::Hovered | button::Status::Pressed => p.accent_pressed,
            _ => p.accent,
        })),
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

fn action_btn_enabled<'a>(
    label: &'a str,
    enabled: bool,
    p: Palette,
    msg: Message,
) -> Element<'a, Message> {
    let b = button(text(label).font(BODY_FONT).size(12).wrapping(text::Wrapping::None))
        .padding([6, 12])
        .style(move |_t, st| button::Style {
            background: Some(Background::Color(if !enabled {
                p.surface_alt
            } else if matches!(st, button::Status::Hovered) {
                p.surface_hover
            } else {
                p.surface_alt
            })),
            text_color: if enabled { p.text } else { p.muted },
            border: Border {
                radius: 8.0.into(),
                color: if enabled { p.border_strong } else { p.border },
                width: 1.0,
            },
            ..Default::default()
        });
    if enabled {
        b.on_press(msg).into()
    } else {
        b.into()
    }
}

fn chip_btn<'a>(
    label: impl text::IntoFragment<'a>,
    active: bool,
    p: Palette,
    msg: Message,
) -> Element<'a, Message> {
    button(text(label).font(BODY_FONT).size(12).wrapping(text::Wrapping::None))
        .padding([6, 12])
        .style(move |_t, st| {
            let hover = matches!(st, button::Status::Hovered);
            button::Style {
                background: Some(Background::Color(if active {
                    if hover {
                        p.accent_pressed
                    } else {
                        p.accent
                    }
                } else if hover {
                    p.surface_hover
                } else {
                    p.surface_alt
                })),
                text_color: if active { p.accent_ink } else { p.text },
                border: Border {
                    radius: 16.0.into(),
                    ..Default::default()
                },
                ..Default::default()
            }
        })
        .on_press(msg)
        .into()
}

fn animated_logo<'a>(app: &'a SonoraApp, size: f32, p: Palette) -> Element<'a, Message> {
    if !app.is_playing {
        return icons::logo_mark(size).into();
    }
    let phase = app.anim_phase;
    let boost = 0.68 + 0.32 * app.audio_level;
    let freqs = [1.4f32, 1.9, 1.2, 2.1, 1.6];
    let offsets = [0.0f32, 1.2, 2.4, 3.6, 4.9];
    let bases = [0.36f32, 0.50, 0.62, 0.48, 0.34];
    let bw = (size * 0.11).max(2.5);
    let gap = (size * 0.055).max(1.5);
    let max_h = size * 0.72;
    let colors = [
        Color { a: 0.74, ..p.accent },
        p.accent,
        p.text,
        p.accent,
        Color { a: 0.74, ..p.accent },
    ];
    let mut r = row![].spacing(gap).align_y(Vertical::Center);
    for i in 0..5 {
        let wave = 0.5 + 0.5 * (phase * freqs[i] + offsets[i]).sin();
        let ratio = (bases[i] * 0.45 + wave * 0.55) * boost;
        let h = (max_h * ratio).clamp(4.0, max_h);
        let c = colors[i];
        r = r.push(
            container(space().width(bw).height(h)).style(move |_| container::Style {
                background: Some(Background::Color(c)),
                border: Border {
                    radius: (bw / 2.0).into(),
                    ..Default::default()
                },
                ..Default::default()
            }),
        );
    }
    container(r)
        .width(size)
        .height(size)
        .center_x(size)
        .center_y(size)
        .style(move |_| container::Style {
            background: Some(Background::Color(p.surface_alt)),
            border: Border {
                radius: (size * 0.25).into(),
                ..Default::default()
            },
            ..Default::default()
        })
        .into()
}

fn now_playing_visualizer<'a>(app: &'a SonoraApp, p: Palette) -> Element<'a, Message> {
    let count = 18usize;
    let phase = app.anim_phase;
    let energy = if app.is_playing {
        (0.28 + app.audio_level * 0.72).clamp(0.2, 1.0)
    } else {
        0.12
    };
    let max_h = 30.0f32;
    let mut r = row![].spacing(4).align_y(Vertical::Center).height(max_h + 4.0);
    for i in 0..count {
        let t = i as f32;
        let env = (std::f32::consts::PI * (t + 0.5) / count as f32).sin();
        let wave = 0.5
            + 0.5
                * (phase * (1.2 + (i % 3) as f32 * 0.35) + t * 0.62)
                    .sin();
        let h = (4.0 + max_h * env * energy * (0.35 + 0.65 * wave)).clamp(3.0, max_h);
        let alpha = (0.35 + 0.55 * env * energy).clamp(0.2, 0.9);
        let c = Color { a: alpha, ..p.accent };
        r = r.push(
            container(space().width(4.0).height(h)).style(move |_| container::Style {
                background: Some(Background::Color(c)),
                border: Border {
                    radius: 2.0.into(),
                    ..Default::default()
                },
                ..Default::default()
            }),
        );
    }
    container(r)
        .width(Length::Fill)
        .center_x(Length::Fill)
        .padding([4, 0])
        .into()
}

fn skeleton_rows<'a>(count: usize, p: Palette) -> Element<'a, Message> {
    let mut col = column![].spacing(8);
    let bar_widths = [180.0_f32, 220.0, 150.0, 200.0, 165.0, 210.0];
    for i in 0..count {
        let tw = bar_widths[i % bar_widths.len()];
        let aw = (tw * 0.58).max(80.0);
        col = col.push(
            container(
                row![
                    container(space().width(40.0).height(40.0)).style(move |_| container::Style {
                        background: Some(Background::Color(p.surface_hover)),
                        border: Border {
                            radius: 6.0.into(),
                            ..Default::default()
                        },
                        ..Default::default()
                    }),
                    column![
                        container(space().width(tw).height(12.0)).style(move |_| container::Style {
                            background: Some(Background::Color(p.surface_hover)),
                            border: Border {
                                radius: 4.0.into(),
                                ..Default::default()
                            },
                            ..Default::default()
                        }),
                        container(space().width(aw).height(9.0)).style(move |_| container::Style {
                            background: Some(Background::Color(p.border)),
                            border: Border {
                                radius: 4.0.into(),
                                ..Default::default()
                            },
                            ..Default::default()
                        }),
                    ]
                    .spacing(6),
                    space().width(Length::Fill),
                ]
                .spacing(12)
                .align_y(Vertical::Center),
            )
            .padding([8, 12])
            .width(Length::Fill)
            .style(move |_| container::Style {
                background: Some(Background::Color(p.surface_alt)),
                border: Border {
                    radius: 8.0.into(),
                    ..Default::default()
                },
                ..Default::default()
            }),
        );
    }
    col.into()
}

fn eq_bars<'a>(app: &'a SonoraApp, color: Color) -> Element<'a, Message> {
    let phase = app.anim_phase;
    let boost = 0.62 + 0.38 * app.audio_level;
    let mut r = row![].spacing(2).align_y(Vertical::Bottom).height(16);
    for i in 0..5 {
        let wave = 0.5 + 0.5 * (phase * (1.3 + (i % 3) as f32 * 0.45) + i as f32 * 1.15).sin();
        let h = (4.0 + 12.0 * wave * boost).clamp(3.0, 16.0);
        r = r.push(
            container(space().width(2.5).height(h)).style(move |_| container::Style {
                background: Some(Background::Color(color)),
                border: Border {
                    radius: 1.5.into(),
                    ..Default::default()
                },
                ..Default::default()
            }),
        );
    }
    container(r).width(22).center_x(22).into()
}

fn track_count_label(n: usize, plural: &'static str) -> String {
    if n == 1 && plural == "tracks" {
        "1 track".to_string()
    } else if n == 1 && plural == "lagu" {
        "1 lagu".to_string()
    } else {
        format!("{n} {plural}")
    }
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

fn format_speed_label(speed: f32) -> &'static str {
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
