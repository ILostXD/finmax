# Request for HolyArrs (idea template, ready to paste)

**Title:** Replace a subtitle HolyArrs did not save, and keep the old one

## What you would like

When I pick a subtitle from "choices" and a file HolyArrs did not save already has that name, let me say "replace it and keep the old one". HolyArrs would move the old file aside (for example into the holding area, so Undo can bring it back) and save the new one in its place.

Today `POST /api/v1/files/{id}/subtitles/choose` answers 409: "a subtitle file HolyArrs did not save is at that name; it is left alone". Leaving it alone is a good default. An optional field such as `"replace": true` would keep that default and only act when a person asks for it. An app calling the API could then offer it too.

## Why it would help you

Most subtitle files in my library were there before HolyArrs, so it treats them as found, not its own. When one of them is bad, I can't fix it from HolyArrs or from an app that uses its API.

Example: my X-Men: First Class had an English file with only the lines spoken in other languages (143 lines; the Romanian file has 1,272). It was named like a full English subtitle, so HolyArrs counted English as done and would not save a full one over it.

## How you do it today

I delete or rename the file by hand on the server, wait for HolyArrs to notice, and then search again.
