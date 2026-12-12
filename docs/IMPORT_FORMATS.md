# Spotify imports

The importer accepts Extended Streaming History arrays and standard Streaming History arrays. JSON field structure determines which schema applies. ZIPs are recognized by their byte signature. Folder scans look for JSON and ZIP files, and ZIP scans inspect JSON entries. Entry paths are never used as filesystem paths.

Extended events use `ts`, `ms_played` and optional track, artist, album, podcast, audiobook and playback fields. Standard exports use `endTime` and `msPlayed`. Standard timestamps are interpreted as UTC. Unknown flags remain null. The importer keeps zero-duration events, normalizes common playback platform strings, and discards usernames, IP addresses, and auxiliary offline timestamps.

JSON is decoded a record at a time. Unsupported rows increment the skipped count. A syntactically damaged file contributes its readable prefix and increments the damaged-file count. Archive, read or SQLite errors roll back the batch. The parser bounds an import to 10,000 filesystem/ZIP entries and 2 GiB of streamed uncompressed input, including discarded ZIP entries.

## Identity and duplicates

Spotify URI takes precedence for tracks and episodes. Fallback track identity is a length-prefixed tuple of content type, artist identity, album identity and case-normalized title. Artists are keyed by content type and normalized name. Albums also use artist identity. Different versions with identical fallback metadata can be indistinguishable.

Event fingerprints include source format, millisecond timestamp, played duration, identified content, normalized platform, country, play reasons and known playback flags. Each fingerprint is numbered from 1 within the files selected for one import. SQLite retains the maximum observed multiplicity across imports. For example, exports containing one and two identical events together leave two events in the database. The selected files should belong to a single export. Selecting multiple overlapping exports as one batch can overcount identical occurrences. Standard and Extended exports use separate fingerprints because their timestamps and available fields differ.

## Filtered history CSV

History streams the full current selection in chronological order, including
search terms, independently of the visible page. Desktop uses a temporary
file in the destination directory. Android writes through the document picker.
The format is UTF-8 with a header, comma separators and CRLF record endings.

```csv
timestamp_utc,played_ms,track,artist,album,type,platform,country,reason_start,reason_end,skipped,offline,shuffle,incognito
```

Timestamps are ISO 8601 UTC. Durations are reported milliseconds. A missing
field is empty, while a present empty string is quoted. Non-null fields are
quoted with embedded quotes doubled. Embedded line breaks are preserved.
Flags use true or false. A leading apostrophe protects formula-like values
beginning with =, +, - or @ after whitespace or BOM, and leading tabs or
line breaks. Spreadsheet behavior varies. Use JSON for unmodified text.
Neither analytical export replaces a SQLite backup.
