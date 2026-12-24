# Latest, history and place information contracts

GET `/api/feeds/latest` and `/api/feeds/history` are wired through `FeedController`,
`FeedService` and the existing repository. Both return `PublishedFeed` arrays for
Gateway cross-country composition. Place information remains an interface only.
Existing feed and place lookup routes stay unchanged.
Latest and History now enrich the bounded page with the existing location rules
before publication wrapping. They preserve observation order, original timestamp
strings and reports without a supported city; only eligible cities receive
`observation.eventLocation`. Gateway passes this field through unchanged.

| Country API | Gateway API | Purpose | Default size |
| --- | --- | --- | --- |
| `/api/feeds/latest` | `/api/news/latest` | Provisional global top news, ordered by publication | 10 total |
| `/api/feeds/history` | `/api/news/history` | Older published observations | 20 total |

## Country timeline contract

`FeedTimelineApi` declares required `nationId`, optional `regionId`, `cityId`,
`keyword` and UTC `asOf`, plus zero-based `page` and `size`. Each JSON array item
is `PublishedFeed`: `{ "observation": <existing SourceDefinition>, "publishedAt":
<ISO instant> }`. Sort by normalized publication time descending, then observation
ID descending. Apply filters before pagination. Keep original source fields intact.

Timeline semantics:

- Use RSS `pubDate` / provider publication time, never `collectedAt`, for age.
- Include Latest publications in `[asOf - 24 hours, asOf]`; History is strictly older
  than that cutoff. Missing `asOf` means current time. Reject future request anchors.
- Exclude missing, invalid, timezone-free or future publication timestamps from both
  timelines rather than silently treating them as archived.
- Validate nonblank supplied strings, nonnegative page, sizes 1–100, and city requiring
  region. Area IDs describe stored collection context, not inferred event location.

`FeedHistoryRepository.latest(...)` applies literal keyword and area filters in
Mongo. It also narrows results to source publication dates that can intersect the
24-hour window, accounting for time zone offsets. The application parses those
timestamps, applies the exact window and sorts by publication time and ID before
paging. The parser is shared with the existing search. This reduces data transfer
from Mongo while preserving original stored dates. An indexed publication field
would also avoid scanning older records as the collection grows.
Latest and History share parsing, sorting and pagination. Current searches retain
collection ordering. History reuses existing locality lookup/rules before paging;
its keyword path reads archived observations instead of returning current news.
There is no arbitrary 30-day archive limit, deletion or data migration.
Place-information controller wiring is not implemented.

## Gateway composition

Without `nationId`, the Gateway requests all configured countries (currently PL and IT)
concurrently and returns one globally chronological `FeedPage`, ten items total for
Latest by default. Optional `nationId` narrows the request. Equal publication times
sort by country ascending then observation ID descending. Importance scoring remains
future work; this endpoint must not claim severity or public-impact ranking.

Each request reads at most two bounded pages per country, retaining offsets only for
emitted observations. The opaque cursor binds the endpoint, countries, keyword, size
and shared `asOf` anchor. Reuse it with unchanged parameters. Invalid cursors return
400; unavailable or malformed country responses return the existing 503 country error.
There is no partial-success response or fallback to collection time.

The anchor freezes the date-window boundary, **not an immutable database snapshot**.
Late insertions can shift offset pagination. Repeated collected observations remain
separate; there is no URL deduplication or exactly-once pagination guarantee.
APISIX and frontend activation are separate work.

## Know more about a resolved place

GET `/api/places/{placeId}/about?nationId=it&language=it` uses a resolved GeoNames
identifier, with optional language preference. The Gateway validates and forwards
this request, passes through sourced country JSON and preserves 400/404 responses.
Country service failures use the existing unavailable response.

The country `PlaceInformation` definition includes place ID/name, country/language,
INTRODUCTION, HISTORY, CULTURE and TRAVEL_TIPS sections with plain text and source
IDs. Sources carry provider/title/language/URL, revision, attribution, license details
and retrieval time. Missing source material must not become invented advice.

The country interface has no implementation. Wikipedia/Wikivoyage matching, clients,
language fallback, caching and content handling remain future owner-led work. There
are no provider requests, generated place descriptions or frontend changes here.
