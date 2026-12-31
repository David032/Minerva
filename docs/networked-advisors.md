---
layout: page
title: Networked Advisors
permalink: /networked-advisors/
---

# Advisors
Resonant supports direct on-device hardware and local-network advisors that provide remote HMI functions.

## On-device Advisors
An on-device advisor is a HAT or similar hardware that allows the user to interact with Resonant in a more organic format.

The current on-device integration controls the BrainCraft HAT Dotstar LEDs directly through the in-process GPIO provider. All configured LEDs show dim blue while Resonant is processing a model call and turn off when the call completes. Missing hardware or a failed LED write does not interrupt the conversation.

Screen support is not yet integrated and remains deferred to [#171](https://github.com/David032/Resonant/issues/171). On-device LED control does not use HTTP endpoints or a separate HMI container.

## Local Advisors
A local advisor is a microcontroller that provides an aspect of HMI for Resonant. It does not provide the same level of functionality as an on-device advisor.

e.g. A neopixel for indicating when it's working, a screen showing recent media from the library, etc.

### Local network advisor spec
* It MUST implement one of the following features: LED, Screen, Audio output, etc.
* It MUST implement a status endpoint.
* It COULD implement more than one feature

### Endpoints
All local network advisors must implement a `/status` endpoint
They must also implement the following endpoints, if they have the hardware:

| Hardware      | Endpoint | Notes |
| ---           | ---      | ---   |
| Neopixel      | \LED     |
| Dotstar       | \LED     |
| Screen        | \SCREEN  |
| OLED          | \TEXT    |
| LCD Character | \TEXT    |
| Audio         | \AUDIO   |

### Devices
The project includes a collection of stubbed local-network advisors in `stubs/local-network-advisors`, which are used in the dev compose file.

There are _currently_ no reference devices for local advisors, however anything with networking capabilities and a neopixel built in would be a good place to start.