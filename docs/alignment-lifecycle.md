# Alignment lifecycle

This document is the one place that defines when bearing alignment starts and stops. Platform UIs
render it; they do not reinvent it. The logic is `AlignmentController` and `AlignmentDismissal` in
`:shared`.

## Start

Opening the alignment surface starts alignment if it is not already running. A bearing that is
already set (by "Align to target", "Align to trail", or an earlier session) is kept; otherwise the
current compass heading seeds it.

## Dismissal

| How the user leaves | Alignment afterwards |
|---|---|
| System Back, back gesture, tap outside the dialog | Stopped |
| "Stop alignment" button or accessibility action | Stopped |
| "Keep running" button | Still running |

`AlignmentDismissal.stopsAlignment` is the single answer. Only "Keep running" is an explicit request
to leave alignment active with no surface; anything the platform treats as a generic cancel stops
it. An iOS port with no Back button maps its own cancel gesture (swipe-down, close control) to
`BACK`.

## What "stopped" means

- `AlignmentController.active` is false.
- No alignment ping earcons play. The alignment claim on beacon playback is released; playback
  itself stops unless audio navigation also holds it.
- Alignment announcements stop.

## Surface state

The visible dialog is saved across configuration changes so rotation cannot hide an alignment that
is still running. A process restart loses alignment state entirely: it comes back stopped.
