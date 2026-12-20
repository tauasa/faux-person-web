# faux-person-web: spec

A Spring Boot web app that generates random names, companies, venues and people with
[faux-person](https://github.com/tauasa/faux-person), for a browser or for
cURL. It is the web counterpart of
[faux-person-fx](https://github.com/tauasa/faux-person-fx): the same three
kinds, the same controls, and the same columns, sorted the same way.

It runs on one EC2 instance behind nginx, at
`https://apps.tauasa.org/faux-person-web`.

## Constraints

| Rule | What it means here |
|---|---|
| Stateless | No session, no cookie, no login. Every request carries everything it needs in its query string |
| No authentication or authorization | Every route is public. The reasons are in [Routes](#routes) |
| Nothing written to disk | Results live only in memory. No temp files, no disk cache in nginx. A restart empties the cache |
| Idempotent | On one release of the app, the same inputs, seed included, give byte-for-byte the same output, on any day, before and after a restart |
| Cached | Once made, a result is served from memory without generating it again |
| Bounded | At most `faux.web.max-count` rows a request (default 5,000), 100 by default, except Companies and Venues, which list faux-person's companies and venues, fixed lists of about 20,000 and 18,000. The cache has a ceiling, and only a few cache misses are built at once |

**Why "on one release".** A release can change the output: a fix to an export
format, or a newer faux-person. So the promise holds per release, and every
ETag names the release (see [Caching](#caching)). Within a release nothing
depends on the date: see [the reference date](#the-reference-date).

## Data model

Generation is faux-person's. The app adds no fields of its own.

| Kind | Path | Columns, in order | Opens sorted by |
|---|---|---|---|
| Names | `/names` | First name, Last name, Native name | Last name |
| Companies | `/companies` | Name, City, State, Country, Domain | None: every company, shuffled by the seed |
| Venues | `/venues` | Name, Kind, Street, City, State, Postal code, Country, Latitude, Longitude, Website, Capacity, Description | None: every venue, shuffled by the seed |
| People | `/people` | First name, Last name, Native name, Gender, Region, DOB, Age, Email, Phone, Street, City, State, Postal code, Country, Job title, Employer, Employer city, Employer state, Employer country, Employer domain | Last name |

Each column has a key, its title in camelCase (`dateOfBirth`,
`employerDomain`). The key names it in the `sort` parameter and in JSON.

Native name (`nativeName`) is the whole name in its own script, as
faux-person gives it: Hangul for South Korean names (전영민), and from 0.4.0
kanji, Cyrillic, Greek, Hebrew, Arabic and Persian for those regions' names
that Wikidata spells in them; blank otherwise. Country (`country`,
`employerCountry`) is a company's headquarters country as an ISO 3166-1 code;
State is blank outside the US. faux-person 0.4.0 adds 4,000 international
companies, and a person works for one in their region's countries. From
faux-person 0.5.0 a person also lives in their employer's country: Country is
the address's country, and outside the US the person's State is blank, Postal
code is blank where GeoNames has none near the street, and Street is blank in
countries with too few streets in Wikidata, such as South Korea. faux-person
0.7.0 has 4,000 US companies in place of 1,500, including every US business
over $2.4 billion in revenue, so about half of `WESTERN` people now work and
live in the US, and emails spell out letters such as ø and ł (bjorn, not
bjrn). Both change what a seed gives: its employers, emails and some
addresses. faux-person 0.8.0 adds `CompanyGenerator.all()`, which the
Companies page lists, and changes no seed's output. faux-person 1.0.0 has
20,000 companies in place of 8,000, half of them in the US, with Dutch ones
for the first time, so it changes every seed's employers and emails, and some
addresses. Like any column, these are in the table, the row's card and every download.

The page's table leaves Native name out when no row in the whole result has
one, such as Western names, so the column doesn't come and go between pages.
Downloads always keep it, so a file's columns don't depend on the seed. When
the column shows, each cell takes its direction from its text (`dir="auto"`),
so Hebrew, Arabic and Persian names sit on the right of the cell, in the table
and in the row's card.

### The reference date

faux-person picks a person's date of birth relative to its clock's today,
which by default is the system clock. With that, `/people?seed=42` would give
people born one day later for each day that passes. So the app gives
faux-person a fixed clock, **2026-01-01**, and every person's date of birth
is worked out from that date, whatever day it is. `GenerationTest` checks the
app's people are those of the reference date and not of another date.

**Age is on the page only.** The People table shows each person's age in whole
years on today's date in UTC, after DOB, and sorts it by date of birth, latest
first, so a seed's order is the same on any day. The downloads leave Age out,
so a seed's files are the same on any day. The table also heads the date of
birth **DOB** and shows a region by its description, such as `South Korea`,
sorting by it; the downloads keep `Date of birth` (key `dateOfBirth`) and the
region's code, such as `ROK`. `Column` holds each part: the downloads' title,
key and value, and the table's own title, text, sort value and whether the
downloads have the column at all.

### A request

| Parameter | Values | Default | Applies to |
|---|---|---|---|
| `count` | 1 to `faux.web.max-count` | `faux.web.default-count` (100) | names, people |
| `seed` | any `long` | none: a random seed is chosen | all |
| `region` | `MIXED` or a faux-person `Region` name, any case | `MIXED` | names, people |
| `real` | `true` or `false` | `false`: employers, and venues, are `[faux]` under `.example` | companies, venues, people |
| `format` | `html`, `csv`, `psv`, `tsv`, `json` | `html` | all |
| `zip` | `true` or `false` | `false` | every format but `html` |
| `sort` | a column key | the kind's default column | all |
| `dir` | `asc`, `desc` | `asc` | all |
| `page` | 1 to the last page | 1 | `html` only |
| `size` | 25, 50, 100, 250 | `faux.web.default-size` (25) | `html` only |
| `name` | at most 100 characters, stripped; blank means none | none: every row | companies, venues |
| `employer` | 1 to the number of companies; with `employerFrom=people`, 1 to `faux.web.max-count` | none: each person has their own employer | people |
| `employerFrom` | `companies` or `people`; only with `employer` | `companies` | people |
| `employerSeed` | any `long`; only with `employerFrom=people`, and then needed | none | people |
| `employerRegion` | `MIXED` or a region code; only with `employerFrom=people` | `MIXED` | people |

A parameter that doesn't apply to the kind is ignored, as in faux-person-fx.

**Companies.** The Companies page lists every company faux-person has, each
once (`CompanyGenerator.all()`, from faux-person 0.8.0), shuffled by the seed
with `java.util.Random`, whose sequence its specification fixes, so a seed
gives the same order on any JVM. It has no `count`. With no `sort` the rows
keep that shuffled order; a header sorts them as on the other pages.

**One employer.** `employer` names one company by where it comes from, not by
its text. With `employerFrom=people`, it's the employer of
the person at that position, from 1, among the people `employerSeed` generates
in `employerRegion`, in the order generated: faux-person draws a person's
employer from companies the app can't name another way, so the person is how
it's found, and the same seed, region and position always give the same
person. Otherwise (`employerFrom=companies`, the default) it's the company at
that position, from 1, among every company in faux-person's own order, with
`real` deciding whether it's the real or the `[faux]` one, whatever order the
Companies page shows them in. `employerSeed` goes only with
`employerFrom=people`: before 1.4.0 a company was a seed's generated companies
and a position among them, and that link would now name another company, so
it's refused rather than followed. faux-person can't set an
employer, so the app generates the people as usual and then gives each that
company and moves their email to its domain, the way faux-person makes an
email from the employer's. Everything else about a person stays as the seed
gives it, including their address: with mixed regions, people live in many
countries while the company has one headquarters. The parameters are part of
the rows key and the ETag. Only numbers cross the request, so no text from a
client reaches a row. A person's employer without its seed, a seed without
`employerFrom=people`, or a position out of range is a `400`.

**Venues.** From faux-person 0.10.0, the Venues page lists every venue
faux-person has (`VenueGenerator.all()`), each once, shuffled by the seed as
Companies is, with the same name filter and no count or region. `real` gives
real venue names and websites; off, each name ends in `[faux]` and each
website is under `.example`. Capacity shows with thousands separators and is
empty where faux-person has none; the downloads have the number, 0 where
unknown. A venue row opens no dialog: nobody works at a venue.

**The name filter.** On Companies, `name` keeps only the companies whose name
starts with it, compared without regard to case (`ora` keeps `Oracle`). A
company keeps its position among every company, so its dialog still names it
for the People page. When nothing matches, the page says "No Matches" in place
of the table, its page links, the downloads and the cURL command, and keeps the
controls to try again. The filter is part
of the sorted key and the ETag, and the links and downloads keep it.

A bad value (a count over the limit, a seed that isn't a number, an unknown
region, sort key or format, a page past the last, a `name` over 100
characters) is a `400 Bad Request` naming the parameter and what it accepts.
Every check runs before anything is generated: the last page is worked out
from the count. On Companies, which has no count, the rows the name filter
leaves decide the last page, so a page past it is refused once they're known.

**The seed.** With a seed, the rows are the ones that seed always gives. With
none, the app picks one, and every response names it in an `X-Faux-Seed`
header; the HTML page also puts it in the seed box and in every link it
writes, so paging and sorting keep the same rows. To get the same rows again,
pass that seed.

## Routes

All under the context path `/faux-person-web` (`/faux-person-web-staging` on
staging). All `GET`.

| Route | Returns | Public because |
|---|---|---|
| `/` | `302` to `/people` | It only redirects |
| `/names`, `/companies`, `/venues`, `/people` | The rows, in the requested format | The app's purpose: synthetic data for anyone. It holds no real or stored data |
| `/health` | `200 ok`, plain text | nginx and the deploy smoke test check it. It reveals nothing |

Anything else is `404`. Every other method is `405`. When the app is too busy
to build a cache miss, the answer is `503` with `Retry-After: 2`.

**Error pages.** A browser (a request that accepts HTML) gets the site's own
page for every 4xx and 5xx, `error.html`, which Spring Boot's error controller
renders. It has tauasa.org's header and footer and the stylesheet, a heading
for the status (Page not found for `404`, Method not allowed for `405`, Busy
for `503`, Something went wrong for any other 5xx, the status's reason for any
other 4xx), a sentence on what to do, and links to People, Companies, Venues and
Names. It never repeats the request's path, the exception or its message, and
has no script. Anything else, such as cURL, keeps a short answer: Spring Boot's
JSON (`status`, `error`, `path`, with no message or trace) for a `404`, `405`
or `500`, and one line of plain text for a busy download. Two cases keep their
own answer: a bad parameter on a rows page shows that page with its message,
so the controls are there to try again; and a request Tomcat refuses before
the app sees it, such as an encoded `/` in the path, gets Tomcat's bare
"HTTP Status 400 – Bad Request", which names no version. nginx answers a
rate-limited request (`429`) and a stopped app (`502`) with its own pages.

### Formats

| `format` | Content type | Body |
|---|---|---|
| `html` | `text/html` | The page: controls, a sortable paged table, links to zips of the other formats, and the cURL command for the CSV |
| `csv` | `text/csv; charset=utf-8` | RFC 4180: header row of column titles, CRLF line ends, a field quoted when it holds a comma, quote, CR or LF, with quotes doubled |
| `psv` | `text/plain; charset=utf-8` | The same with `\|` for the comma and LF line ends |
| `tsv` | `text/tab-separated-values; charset=utf-8` | The same with a tab and LF line ends |
| `json` | `application/json` | An array of objects keyed by column key. Strings, and dates as `YYYY-MM-DD` strings |

The non-HTML formats hold every row the `name` filter keeps, sorted by `sort`
and `dir`, with no paging. Unless zipped, they carry
`Content-Disposition: inline; filename="<kind>-<seed>.<ext>"`,
so a browser that saves one names it usefully. All files are UTF-8 with no
byte-order mark. Zipped or not, each carries
`Link: <https://github.com/tauasa/faux-person-web/blob/main/NOTICE>; rel="license"`,
since a bare CSV or JSON file has no room for the credit.

**Zipped.** With `zip=true` the response is `application/zip`, as an
`attachment` named `<kind>-<seed>.<ext>.zip`, and holds two files: the same
bytes as without it, then `NOTICE.txt`, the repo's [NOTICE](NOTICE), which
credits the data as GeoNames's CC BY 4.0 license asks a copy to. `<ext>` is `txt` for `psv` and `tsv`, so those two share a
name. The archive is made in memory. The files in it are always
dated 2026-01-01 00:00, so the same request gives the same archive on the same
Java runtime. A Java or zlib update can compress it differently under the same
ETag; the file inside stays the same.

The CSV, pipe and JSON writers are faux-person-fx's `Exporter`, extended with
tab-delimited output.

## Caching

Three layers, all in memory. Caffeine provides each one, bounded by weight.
Past a ceiling it drops entries, choosing by how often and how recently each
was used.

| Cache | Key | Holds | Weighed by |
|---|---|---|---|
| Rows | kind, count (0 on Companies), seed, region, real, employer | The generated rows: on Companies, every company in the seed's order | Row count |
| Sorted | rows key + sort + dir + name filter | The rows the filter keeps, in that order (references, not copies) | Row count |
| Bodies | sorted key + format (not `html`) + zip | The finished body bytes | Bytes |

- **One generation per key.** Concurrent requests for the same key wait on
  one computation instead of each running it.
- **The ceilings are configurable:** `faux.web.cache.max-rows` (default
  200,000 across the rows and sorted caches) and `faux.web.cache.max-body-bytes`
  (default 64 MB). A dropped entry is made again on demand, the same as
  before, because generation is deterministic.
- **A limit on cache misses.** A request that misses takes one of
  `faux.web.max-concurrent` work permits (default 4) for its whole path:
  generating, sorting and writing the body. It takes the permit before it
  touches the caches, so nothing waits for a permit inside the cache's own
  locking. A miss that can't get one within `faux.web.max-wait-millis`
  (default 2,000) is refused with `503`. So however many requests miss at
  once, only four are being built, and memory stays bounded. Cache hits need
  no permit. Tomcat serves at most 32 requests at once.
- **HTML pages are built per request** from the cached sorted rows: one page
  of at most 250 rows through a template. That keeps the body cache from
  holding a copy of every page of every table. It's the only per-request work
  left, and it does no generating.
- **HTTP caching.** Every response for a request that names its seed has a
  strong `ETag` and `Cache-Control: public, max-age=86400, immutable`, except
  the People page: its ages are counted to today, so its ETag also hashes
  today's date in UTC, and it's cached only until the next midnight in UTC,
  without `immutable`. A People download has no ages, so it keeps the rule. The
  ETag is a hash of the request's inputs and the release:
  `<app version>+faux-person-<version>+<commit>+<build time>`, the commit set by
  the deploy (`-Dbuild.id`). The build time is there because the page shows it.
  A build from another commit or another minute gives new ETags, so no client
  is told an old body is current. An `If-None-Match` that matches gets `304`
  before anything
  is generated or rendered. A response to a request without a seed gets
  `Cache-Control: no-store`, because a repeat would pick another seed.
- **The page's own files** are linked as `/app.css?v=<hash of its content>`, and
  `/app.js` the same way, so after a release changes a file, a new page doesn't
  use the copy a browser kept. It's a query, not part of the name, so a page
  kept from an older release still loads, but with the current release's files:
  keep them working with the last day's pages. A browser that stored the newer
  bytes under an older address can still use them briefly after a rollback.
- **Nothing reaches disk.** nginx proxies without `proxy_cache` and buffers in
  memory (`proxy_max_temp_file_size 0`). The app's `/tmp` is in memory.

What "no compute" means precisely: a cached request generates nothing and
formats nothing. It still costs a hash lookup and the copy of the bytes to
the socket, and an HTML page still renders its template.

### Memory, measured

Measured while `max-count` was 10,000, and not again since: single requests are
smaller now, and the cache ceilings are the same. With a 384 MB heap, 30 distinct 10,000-person requests in JSON and CSV (past
both ceilings) left 180 MB of heap live after a full collection, and eight
more 10,000-person requests at once all succeeded. The process used 555 MB.
So each environment runs with `-Xmx384m` and systemd's `MemoryMax=768M`, and
both fit on the 2 GB instance with nginx.

## The page

One server-rendered page per kind (Thymeleaf, escaping on). It works without
JavaScript. A small script adds what the desktop app has and a plain form
can't do.

- **tauasa.org's header and footer**, copied from its `web/index.html`: the
  logo and Home, Projects and About links (to `https://tauasa.org/`), and the
  copyright and social icons, in that site's colors. They live once, in
  `templates/fragments/site.html`, which this page and the error page include.
  A change there has to be copied here.
- **Tabs** People, Companies, Venues, Names, as links, in that order, as faux-person-fx has them.
- **Controls**, in faux-person-fx's order: Count (names and people), Region (names and people),
  Seed, a **Random** button that clears the seed, Real companies (companies
  and people), Format, Zip file, Name starts with (companies), and **Generate**,
  which reads **Filter** on Companies, since it lists rather than generates. Count, on People and
  Names, is a select of the company dialog's counts (10 to 5,000, those up to `max-count`), with the
  count asked for selected; a count a link carries that isn't one of them is added in order. Count, Region and Real companies show only
  where they apply. Region lists Mixed, then faux-person's regions in
  alphabetical order of their descriptions (a sorted list only: faux-person's own
  order, which decides who a seed generates, is unchanged), each by its description from faux-person 0.6.0 (`South Korea`,
  `Israel`, `North Africa`), while the `region` parameter keeps the codes
  (`ROK`, `HEB`, `NAF`).
- **The table.** Each header is a link that sorts by that column, then
  reverses on a second click, with an arrow on the sorted column. Above it,
  on one line: the seed, "Rows 26–50 of 5,000" centered, and "Page 2 of 200"
  with the page links on the right. Below it: rows per page on the left, the
  same page number and links on the right. Up to 900px wide the top line stacks.
- **After generating**, the seed box shows the seed behind the rows, as
  faux-person-fx does.
- **Copy seed.** An icon after the seed above the table copies it, then shows a
  check mark for a moment. Like the cURL Copy button, it shows only with the
  script and where the browser offers clipboard access.
- **Seed history.** The seed box offers the seeds this browser used before,
  newest first: up to 20 each for Names, Companies, Venues and People. The script
  keeps them in the browser's `localStorage`. The server never sees the list.
- **A person's dialog**, on People. A row under the mouse is highlighted, and
  the pointer shows it can be clicked. Clicking it, or Enter or Space on it
  (the script makes each row focusable), opens a modal dialog titled with the
  person's first and last name, with each column the table shows, title and
  value, two to a line from 760px wide and one below that. **Copy** copies them
  as `Title: value` lines, one per field, shows "Copied" for a moment and
  announces it; it shows only where the browser offers clipboard access.
  **Close**, Escape or a click outside the dialog closes it. It changes nothing, so it submits nothing.
  It needs the script; without it, the rows do nothing.
- **The person's employer**, from the person's dialog. The Employer value is a
  button that looks like a link (`link-button`: the accent color, underlined),
  so a click, or Enter or Space on it, works. It closes the person's dialog and
  opens a company dialog titled with the employer's name, with the same fields
  as a row on Companies (Name, City, State, Country, Domain), taken from the
  person's Employer columns. Like the Companies page's dialog, it offers
  "Generate <select> People" with **Generate**, which closes it and opens the
  People page with that many new people who all work for that employer. Each
  person row carries its position among the people generated (`data-person`),
  and the form sends it as `employer`, with `employerSeed` the page's seed,
  `employerFrom=people`, `employerRegion` the page's region and `real`. When
  everyone on the page already works for one company, the form sends that
  company's own parameters instead, so Generate makes more people for it.
  **Close**, Escape or a click outside closes it. Copy in the person's dialog still copies the
  employer's name as text.
- **A row's card**, on Names. A second after the mouse moves onto a row, the row is
  outlined and a card shows below it, or above it if there's no room below, or
  over part of it if there's room on neither side. The card has each column's
  title and value, two to a line from 760px wide and one below that, and a
  **Copy** button that copies them as `Title: value` lines, one per field. It
  stays open while the mouse is on the row or the card, and closes when the
  mouse leaves them. Escape, a click elsewhere or resizing the window closes it
  until the mouse moves to another row. Dragging to select text doesn't open
  one. It's for mouse users only: touch has no hover, and the keyboard can't
  open it. The Copy button shows only where the browser offers clipboard
  access.
- **A company's dialog**, on Companies, in place of the card. A row under the
  mouse is highlighted, and the pointer shows it can be clicked. Clicking it,
  or Enter or Space on it (the script makes each row focusable), opens a modal
  dialog (`<dialog>`, `showModal()`) titled with the company's name, with each
  column's title and value, then **Generate** `<select>` **People** and the
  **Generate** and **Close** buttons. The select offers 10, 25, 50, 100, 250,
  500, 1,000, 2,500 and 5,000, those up to `max-count` (just `max-count` when
  it's under 10), with 10 selected. **Close**, Escape or a click outside the dialog closes it.
  **Generate** closes it and submits a plain `GET` form to `/people` with
  `count`, `employer` and `real`, which opens the People tab
  with that many people working for the company. The page writes the dialog
  with the page's real setting; each row carries its company's position among
  every company in `data-employer`, which the script copies in when the row is clicked. A drag
  to select text doesn't open it. It needs the script; without it, the rows
  do nothing.
- **One employer on the People page.** With `employer`, a
  line under the controls says "Everyone works for" the company, with a **Give
  each their own employer** link to the same people without them. The line
  sits on a yellow background, in light and dark, so it's seen; its link takes
  the line's text color, since the accent blue is too faint on yellow. The form
  keeps the employer parameters as hidden fields, and every link the page writes keeps them.
- **Other formats.** Filled buttons that change color on hover, linking to the
  same rows as CSV, pipe, tab-delimited and JSON, each in a zip file, and the
  cURL command for the CSV, with a Copy button. **Zip
  file** beside Format does the same for a file the form gives. It starts
  ticked, so a file comes with its data credit. The script disables and
  unticks it while Format is HTML, and puts back the person's last choice for
  any other format; without the script it does nothing there. The `zip`
  parameter still defaults to `false`, so the cURL command is unchanged.
- **Data credit**, in the license note, on the page and its error page:
  Wikidata (CC0 1.0), GeoNames under CC BY 4.0 with the changes faux-person
  made to it, which that license asks for, and US Census Bureau TIGER/Line,
  worded as [NOTICE](NOTICE) words it. The downloads carry NOTICE too: see *Zipped*.
- **Version and build**, under the panel, on the right of the license note:
  `v<app version>[yyyyMMdd-HHmm]`, with no label, the time Maven built the
  jar, in UTC. Up to 900px wide it goes below the note. A browser may show a
  page it kept, with the older build, for up to a day.
- **About**, as faux-person-fx's Help > About. The script makes the version
  and build a button, with a dotted underline, that opens a modal dialog, on
  the page and its error page. It shows: `faux-person-web`; its version, when
  it was built, and the commit, linked to it on GitHub for a deployed build
  and `local` otherwise; what it does, in one line; links to
  https://github.com/tauasa/faux-person-web, https://github.com/tauasa/faux-person
  and https://tauasa.org; `MIT License. Copyright (c) 2026 Tauasa Timoteo.`;
  what the jar is built with and their licenses, as their POMs give them:
  faux-person (MIT); Spring Boot, Spring Framework, Apache Tomcat, Thymeleaf
  with AttoParser and unbescape, Jackson, Caffeine, Micrometer, Log4j API,
  SnakeYAML, Commons Logging, JSpecify and Error Prone annotations (Apache
  2.0); Logback (EPL 2.0 or LGPL 2.1); SLF4J (MIT); Jakarta Annotations (EPL
  2.0 or GPL v2 with the Classpath Exception); and the data credit. That list
  is written in the template: a change to the dependencies has to change it.
  **Close**, Escape or a click outside closes it. Without the script, the
  version stays text.
- **Light and dark** follow the browser's `prefers-color-scheme`. Dark uses
  tauasa.org's colors: its navy page and panels, and its gold for links and
  buttons.

faux-person-fx shows a record dialog on double-click. Here a click does that
on People and Companies, and on Names a row's card does it for mouse users,
on hover.

## Security

The app is public and unauthenticated, so the risks are abuse, injection and
the deploy chain, not access.

**Abuse.**
- **Cost per request is capped:** `max-count` rows, at most four cache misses
  built at once (others wait two seconds, then `503`), and cache ceilings that
  bound memory however many distinct seeds are asked for.
- **nginx limits each client address:** 10 requests a second with bursts of
  10, and 4 connections at once. Past either, `429`. Production and staging
  have separate limits.
- **Slow readers are dropped** after 15 seconds (`send_timeout`), so they
  can't hold the app's threads.
- **Each environment's memory is capped** by systemd (`MemoryMax=768M`), so
  one can't starve the other or nginx. Staging also gets at most half of one
  CPU (`CPUQuota=50%`), so traffic to it can't use up the CPU credits
  production needs.
- **The instance uses standard CPU credits,** so a CPU flood slows it down
  rather than running up a bill.

**Injection.**
- Thymeleaf escapes every value on the page, and the exporter escapes JSON
  strings. The values are generated, never taken from the request, except the
  parameters, which are parsed into numbers and enums before use. The one
  text parameter, `name`, is at most 100 characters, is only compared with
  the rows' names, and is shown back only in its own field, escaped. Error
  messages don't repeat what was sent.
- The two headers built from a request, `Content-Disposition` and
  `X-Faux-Seed`, carry only a parsed `long`.
- nginx passes a fixed `Host` and `X-Forwarded-*` to the app, so links and the
  cURL command always name `https://apps.tauasa.org`, whatever a client sends.
- SSM parameters are checked by pattern (letters, digits, `.`, `_`, `-`)
  before they reach a shell.

**Headers on every response:**
- `Content-Security-Policy: default-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'`. The page has no inline script or style.
- `X-Content-Type-Options: nosniff`
- `Referrer-Policy: no-referrer`
- nginx adds `Strict-Transport-Security`.

**The host.**
- The app listens on `127.0.0.1` only. nginx is the only way in, over HTTPS.
  Port 80 only redirects and answers Let's Encrypt's checks. IPv4 only.
- No SSH: the instance is reached through AWS Systems Manager.
- Each environment runs as its own unprivileged user, can bind only its own
  port, sees a read-only file system, and can't reach the instance's metadata
  service, where the instance role's credentials are.

**The deploy chain.** The repo is public, so its pull requests come from
anyone.
- **Staging can't touch production.** Staging's SSM document runs only the
  fixed commands in `infra/host.yaml`: it swaps staging's jar and restarts
  staging. It runs no script from the package and changes no shared file.
  Everything shared (packages, users, the unit, nginx, the certificate) is
  set up only by `deploy/install.sh`, which only production's document runs,
  and production deploys only on a person's typed confirmation.
- **Build code never runs where AWS credentials can be had.** Maven, its
  plugins, the tests and every dependency run in a `build` job with read-only
  permissions and no environment. The `deploy` job, the only one that can
  request an AWS token, runs no project build code.
- **Each deploy role** trusts only its own GitHub environment in this
  repository, can write only its own prefix in the bucket, and can run only
  its own document. Both GitHub environments accept only `main`.
- **The smoke test runs in a job of its own,** with no AWS token, after the
  deploy job.
- **Accepted:** reading an SSM command's output can't be scoped by resource,
  so either deploy role can read the output of any SSM command in the
  account. The outputs here hold install logs, no secrets.
- **Accepted:** the staging app can open a connection to production's port on
  the instance, getting around nginx's per-client limits. Only code merged to
  `main` runs as staging, and the same code reaches production with its next
  deploy, so this adds no new way in. A firewall rule per user would close it
  if that ever changes.

## Configuration

`src/main/resources/application.properties`, or any Spring Boot way of
setting a property. On the server, set one as an environment variable in
`deploy/env/<environment>.env` (`FAUX_WEB_MAX_COUNT=2000`), which the next
production deploy installs.

| Property | Default | Does |
|---|---|---|
| `faux.web.default-count` | 100 | The count when none is given |
| `faux.web.max-count` | 5000 | The most rows one request may ask for |
| `faux.web.default-size` | 25 | Rows per page when a request gives none: 25, 50, 100 or 250 |
| `faux.web.cache.max-rows` | 200000 | The rows the row and sorted caches hold together |
| `faux.web.cache.max-body-bytes` | 67108864 | The bytes the body cache holds |
| `faux.web.max-concurrent` | 4 | Cache misses built at once |
| `faux.web.max-wait-millis` | 2000 | How long a miss waits for its turn before `503` |
| `server.port` | 8080 | Staging uses 8081 |
| `server.servlet.context-path` | `/faux-person-web` | Staging uses `/faux-person-web-staging` |

The app refuses to start if `default-count` isn't from 1 to `max-count`,
`default-size` isn't a size the page offers, a
ceiling or `max-concurrent` isn't positive, or `max-wait-millis` is negative.

## Hosting

| Piece | Choice |
|---|---|
| Instance | One `t4g.small` (2 vCPU Arm, 2 GB), Ubuntu 24.04, in `us-east-1`, standard CPU credits |
| Address | An Elastic IP, and an `A` record `apps.tauasa.org` in tauasa.org's Route 53 zone |
| TLS | Let's Encrypt through certbot, renewed by certbot's timer, which reloads nginx |
| Processes | A systemd template unit: `faux-person-web@production` on 8080 and `faux-person-web@staging` on 8081, each as its own user, `-Xmx384m` |
| nginx | `/faux-person-web/` to 8080 and `/faux-person-web-staging/` to 8081, with the limits above. Its own errors get the site's pages from `deploy/nginx/errors/` (installed in `/var/www/apps-errors/`, served from an internal `/_errors/` location): Page not found for `404`, Too many requests for `429`, Bad request for `400`, `408`, `413` and `414`, and Something went wrong for `500`, `502`, `503` and `504`, as when the app is stopped or restarting. Each is self-contained HTML, since the app may be down, and keeps its status. The app's own error responses pass through unchanged |
| Infrastructure as code | `infra/host.yaml`, one CloudFormation stack: instance, security group (80 and 443 only), Elastic IP, DNS record, an S3 bucket for releases, the instance's role, and one deploy role and one SSM document per environment |
| Deploy | GitHub Actions through OIDC, no stored keys. A `build` job tests and packages; a `deploy` job uploads the release to S3, runs the environment's SSM document, and smoke-tests over HTTPS |
| Staging | Deploys the jar on every merge to `main` |
| Production | Starts by hand, from `main` only, when the person types `deploy to production`. Also sets up the host |

The stack is applied by hand, never by CI, as tauasa.org's bootstrap is: CI
can deploy code but can't change infrastructure.

**The first deploy is production's,** because production's deploy is what
sets up the host; staging's document refuses to run on a host that isn't set
up. After that, staging deploys on every merge. A change to `deploy/` (nginx,
the unit, the settings) reaches the host only with a production deploy, so
staging doesn't try it first: check such a change locally before deploying
it.

**Rollback:**
- A bad release: revert the change on `main` and run the production deploy.
- Faster, on the instance: each environment keeps the release before the
  current one as `faux-person-web.jar.previous`. Put it back and restart
  (infra/README.md has the commands).
- The bucket keeps each release 30 days, for reference; no workflow
  redeploys one from it.

## Beyond the request

The request asked for the app at `/faux-person-web` behind nginx on one
instance. These were added; each can be dropped.

| Addition | Why | Cost |
|---|---|---|
| A staging copy at `/faux-person-web-staging` on the same instance | The factory's rule: staging before production, on production's configuration | About 555 MB of the instance's 2 GB, and a public second address |
| nginx limits (rate and connections) and the app's limit on concurrent misses | A public, unauthenticated service has to cap what one client can make it do | Heavy users see `429` or `503` and retry |
| HTML pages rendered per request from cached rows | Caching every page of every table would multiply memory for little gain | A template render per page view |
| Ages on the People page only, and a fixed reference date | Downloads that changed with the date wouldn't be idempotent | A People page's ETag and caching follow the date; a download has no Age |

## Tests, and what each protects

| Test | Protects |
|---|---|
| `GenerationTest` | The same key gives equal rows from separate generators; people don't depend on today's date; parameters that don't apply can't split the cache; Companies are every company once, shuffled by the seed, with no count to split their cache; with an employer, every person works for the company at that position among every company, real or not, with an email at its domain and everything else unchanged, and the employer splits the people cache only |
| `RowsRequestTest` | Defaults, the count limit, bad seeds, regions, sort keys, formats, pages and sizes are refused with the parameter named; a company employer is a position among every company, and a seed with it is refused as an old link; a person's employer needs its seed and a position in range; the employer is ignored off the People page; the name filter is stripped, at most 100 characters, and ignored off Companies; settings that make no sense stop the app; the default rows per page comes from the settings, and must be a size the page offers |
| `ExporterTest` | CSV, pipe, tab and JSON bodies: quoting, line ends, escaping, the header row, no byte-order mark |
| `CacheTest` | A repeat generates nothing; orders and formats share one generation; the ceilings hold; a restarted store makes the same bytes; one key generates once under concurrency; when every permit is taken a miss is refused and a hit is served; a zip is its own body, made once |
| `RowsControllerTest` | Each format's status, type, file name and seed header; the same bytes and ETag for the same seed; `304`; `no-store` without a seed; `400` naming the parameter, as text and as the page; a page past the last, and past the last the name filter leaves; the name filter keeps only names that start with it, in any case, the page offers it on Companies only and its links keep it, it's ignored on Names, and it changes the ETag; `503` with `Retry-After` when busy; the ETag changes with the employer; Companies lists every company once, whatever the count; root, health, `404`, `405`; the cURL command's address; a zip holds the same file and NOTICE.txt and nothing else, every file links to NOTICE, the NOTICE credits GeoNames with its license and changes, a zip has its own ETag, and is the same bytes in any time zone |
| `PageTest` | The page shows its seed and every link keeps it; pages hold the right slice; headers sort and reverse; Region and Real companies show only where they apply; Region's options are Mixed, then descriptions A to Z, and send the codes; People show DOB, Age and Region descriptions while downloads keep their columns; a People page's ETag changes by the day and is cached until midnight; one active tab; no inline script or style, on the error page too; the script's and stylesheet's addresses carry a hash of their content, and older addresses still load; the same page number and links above and below the table, in order; the site header and footer, on the HTML 400 page too; the data credit, on the HTML 400 page too; the version and build time, on the HTML 400 page too, and the build time in the ETag's version; the copy icon follows the seed, named and hidden until the script runs, and isn't on the error page; every format is offered once, in a zip; Native name is left off the page, not the download, when no row has one, and its cells carry `dir="auto"`; each Companies row carries the position of its own company, and only that page carries them and the dialog; the dialog reads Generate, a select, People, then Generate and Close, posts to the People page with the page's real setting and no seed, and offers only counts a request may ask for, 10 first; only People has the person dialog, with Copy, hidden until the script finds the clipboard, then Close, and no form; a People page with an employer shows it, keeps it in the form and every link, and links once to the same people without it; Companies has Filter in place of Generate and no Count, lists every company, and its links carry no count; Count on People and Names is a select of the dialog's counts with the count asked for selected, and a linked count kept in order; the page and its error page have the About dialog, with the pom's version and faux-person version, when it was built, the links, the license and copyright, what it's built with and their licenses, the data credit and Close |
| `BuildInfoTest` | A deployed build links its commit; a local one, or anything that isn't a hex commit, isn't linked; values Maven didn't fill in fall back |
| `SecurityHeadersTest` | The headers on every response, error pages and redirects included |
| `ErrorPageTest` | A browser gets the site's page for `404`, `405`, `500` and a busy `503`, with the header, footer, stylesheet and links back, the security headers, no script and no path or exception detail, and `Retry-After` when busy; cURL keeps JSON for `404` and `500`, with no detail, and plain text for a busy file; a bad parameter still shows the rows page |

`HttpTest` is their base: it starts the app on a random port and calls it
over HTTP. `mvn verify` runs them all; CI runs it on every pull request, and
smoke-tests the jar.
