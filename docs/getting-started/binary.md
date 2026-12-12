---
description: How to run Lavalink as a standalone binary
---

# Standalone Binary

## Prerequisites

Install Java 17 or higher. You can download it [here](https://www.azul.com/downloads/?package=jdk#zulu).

## Installation

Download the latest `Lavalink.jar` from [GitHub](https://github.com/lavalink-devs/Lavalink/releases/latest).

Create a new directory and place the `Lavalink.jar` file inside it. This will be your Lavalink installation directory.

!!! tip

    `Lavalink.jar` contains the native libraries for every supported platform.
    If you only run Lavalink on one platform, you can download the smaller jar for it instead and rename it to `Lavalink.jar`:

    | Jar                             | Platform                                                   |
    |---------------------------------|------------------------------------------------------------|
    | `Lavalink-linux-amd64.jar`      | Linux x86-64 (glibc)                                       |
    | `Lavalink-linux-arm64.jar`      | Linux aarch64 (glibc)                                      |
    | `Lavalink-linux-arm.jar`        | Linux arm (glibc), Java `os.arch` is `arm`                 |
    | `Lavalink-linux-armhf.jar`      | Linux arm (glibc), Java `os.arch` is `armhf`               |
    | `Lavalink-linux-aarch32.jar`    | Linux arm (glibc), Java `os.arch` is `aarch32` or `armv8l` |
    | `Lavalink-linux-x86.jar`        | Linux x86 (glibc)                                          |
    | `Lavalink-linux-musl-amd64.jar` | Linux x86-64 (musl, e.g. Alpine)                           |
    | `Lavalink-linux-musl-arm64.jar` | Linux aarch64 (musl, e.g. Alpine)                          |
    | `Lavalink-windows-amd64.jar`    | Windows x86-64                                             |
    | `Lavalink-windows-x86.jar`      | Windows x86                                                |
    | `Lavalink-windows-arm64.jar`    | Windows aarch64                                            |
    | `Lavalink-macos.jar`            | macOS (x86-64 & aarch64)                                   |

## Configuration

Check out the [configuration](../configuration/index.md) page to learn how to configure Lavalink.
The recommended way would be to use a [Config File](../configuration/config/file.md).

## Running Lavalink

Now run the following command in the directory where you placed the `Lavalink.jar` file.

```bash
java -jar Lavalink.jar
```

Now keep your terminal open and wait for Lavalink to start.
If you want to run Lavalink in the background we recommend checking out either [Screen](https://www.gnu.org/software/screen/), [Systemd](systemd.md), or [Docker](docker.md).
