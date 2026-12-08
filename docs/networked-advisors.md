---
layout: page
title: Networked Advisors
permalink: /networked-advisors/
---

# Advisors
Minerva supports two types of networked advisors. On device advisors, which provide a nicer human-machine interface,
and local network advisors which provide smaller remote hmi functions.

## On-device Advisors
An on-device advisor is a HAT or similar hardware that allows for the end user to interact with Minerva in a more organic format.

### On-device advisor spec
* It MUST implement a screen capable of drawing graphics. i.e. not a character oled, or 16*2.
* It MUST implement either a neopixel or dotstar array. A minimum length of 1 pixel, but more should be accounted for
* It SHOULD implement a way to play audio.
* It COULD support recording audio and sending it back to Minerva.

### Endpoints

| Hardware        | Endpoint | Mandatory | Used For            | Notes                              |
|-----------------|----------|-----------|---------------------|------------------------------------|
| Screen          | /DISPLAY | ✅        | Displaying graphics |                                    |
| Programable LED | /LEDS    | ✅        | Indicating activity | Covers both Neopixels and Dotstars |
| Audio Output    | /Audio   |           | Playing sounds      |                                    |

The on-device advisor stub exposes `GET /ping` as its health check. Its `POST /DISPLAY` and `POST /LEDS` endpoints accept the command as a raw `text/plain` request body, such as `THINKING`, `HEARTBEAT`, or `CLEAR`.


### Devices
Adafruit's Braincraft HAT is reference hardware.

The project includes a stubbed on-device advisor in `stubs/on-device-advisor`, which is used in the dev compose file

## Local Advisors
A local advisor is a microcontroller that provides an aspect of HMI for Minerva. It does not provide the same level of 
functionality as an on-device advisor.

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