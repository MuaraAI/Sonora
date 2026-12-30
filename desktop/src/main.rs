#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod app;
mod audio;
mod backup;
mod db;
mod discord_rpc;
mod domain;
mod icons;
mod importer;
mod ipc;
mod remote;
mod scanner;
mod share_card;
mod sync;
mod theme;
mod ui;

use app::SonoraApp;
use iced::window;
use theme::{FONT_BODY, FONT_DISPLAY_BOLD, FONT_DISPLAY_SEMIBOLD, FONT_MONO};

fn main() -> iced::Result {
    let args: Vec<String> = std::env::args().collect();
    if args.len() >= 2 {
        match args[1].as_str() {
            "ctl" => std::process::exit(ipc::run_cli(&args[2..])),
            "mcp" => std::process::exit(ipc::run_mcp_stdio()),
            _ => {}
        }
    }
    iced::application(SonoraApp::boot, SonoraApp::update, SonoraApp::view)
        .title(SonoraApp::title)
        .subscription(SonoraApp::subscription)
        .theme(SonoraApp::iced_theme)
        .font(FONT_DISPLAY_BOLD)
        .font(FONT_DISPLAY_SEMIBOLD)
        .font(FONT_BODY)
        .font(FONT_MONO)
        .window(window::Settings {
            size: iced::Size::new(1180.0, 760.0),
            min_size: Some(iced::Size::new(620.0, 480.0)),
            icon: icons::build_window_icon(),
            ..Default::default()
        })
        .run()
}
