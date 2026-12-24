<div align="center">

# MSM8916 Web SMS

**A lightweight browser-based SMS messenger for the MSM8916 modem.**

<img src="docs/images/modem.webp" alt="The MSM8916 4G/5G Wi-Fi modem running the Web SMS project" width="360">

*The modem behind the project.*

</div>

---

## Overview

MSM8916 Web SMS turns the modem into a small, self-hosted SMS hub. The Android service collects messages and serves a web interface that can be opened from another device on the local network.

The interface brings incoming and outgoing messages together in conversations, making it possible to read and manage SMS without using the modem's own screen.

## Features

- Automatic SMS collection and service startup after reboot.
- Browser-based conversation view and message sending.
- SMS delivery-status reporting when supported by the carrier.
- Message and conversation selection and deletion.

