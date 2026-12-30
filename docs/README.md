# Sonora Documentation

[English](README.md) | [Bahasa Indonesia](README_ID.md)

Documentation for Sonora `0.0.24`, a native **Android & Desktop (Windows, Linux, macOS)** music player built by MuaraAI alongside Mediora.

- [Architecture](architecture.md): Android & Desktop layer breakdown, Mermaid diagram, Room v4 / SQLite schemas, streaming cache, security, and contributor invariants.
- [Building from source](building.md): Desktop (Rust + `iced`) builds, Android prerequisites, optional `libmediora.so` cross-compile, Gradle builds, `adb` install, and checksum verification.
- [Security & Privacy](security.md): Verified encryption, LAN sync, IPC isolation, URL/archive guards, and honest non-goals.
- [Performance Budget](performance-budget.md): Hard CI size gates, RAM/startup targets, and pre-release `./scripts/bench.sh` rules.
- [Features guide](features.md): Feature reference (Desktop & Android) and known limitations.
- [Design System](../DESIGN.md): Color tokens (Dark & Light), typography, geometry, and share card specs.
- [Engineering Guide](../AGENTS.md): Repository rules, mandatory checklists, and security practices.
