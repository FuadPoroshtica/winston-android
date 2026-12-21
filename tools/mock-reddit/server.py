#!/usr/bin/env python3
"""A small mock of Reddit's OAuth + API for exercising the Winston Android app without a Reddit API app.

Setup:  ./make_media.sh                      (once; sample images and videos, needs ffmpeg 6+)
Run:    python3 server.py [port]             (default 8765, Python 3.9+, standard library only)
Then:   adb reverse tcp:8765 tcp:8765
        adb shell am start -n lo.cafe.winston.debug/lo.cafe.winston.MainActivity \
            --es mockServer http://127.0.0.1:8765 --ez mockAccount true

Responses follow the shapes of Reddit's real JSON. Everything is deterministic: post and comment ids encode
what to generate, so any id the app asks for again comes back the same. Writes (votes, replies, edits)
are acknowledged but not stored.
"""
import json
import os
import random
import re
import struct
import sys
import time
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs, urlencode

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8765
BASE = f"http://127.0.0.1:{PORT}"
HERE = os.path.dirname(os.path.abspath(__file__))
MEDIA = os.path.join(HERE, "media")
NOW = time.time()
ME = "mock_user"
PAGE = 12
PAGES = 4


def dims(name):
    """Width and height of a JPEG, read from its start-of-frame segment."""
    with open(os.path.join(MEDIA, name), "rb") as f:
        data = f.read()
    i = 2  # after SOI
    while i + 9 < len(data):
        if data[i] != 0xFF:
            i += 1
            continue
        marker = data[i + 1]
        if 0xC0 <= marker <= 0xCF and marker not in (0xC4, 0xC8, 0xCC):
            height, width = struct.unpack(">HH", data[i + 5:i + 9])
            return width, height
        i += 2 + struct.unpack(">H", data[i + 2:i + 4])[0]
    raise ValueError(f"{name}: no JPEG frame header")


if not os.path.isfile(os.path.join(MEDIA, "photo1.jpg")):
    sys.exit("Sample media is missing: run ./make_media.sh first.")

PHOTOS = [f"photo{i}.jpg" for i in range(1, 9)]
PHOTO_DIMS = {p: dims(p) for p in PHOTOS}
ICONS = [f"icon{i}.jpg" for i in range(1, 41)]


def media(name):
    return f"{BASE}/media/{name}"


def h(s):
    return zlib.crc32(s.encode())


SUBS = [
    ("Android", "Android", "#3DDC84", 4_200_000),
    ("foldables", "Foldable phones and tablets", "#7B61FF", 61_000),
    ("pics", "Reddit Pics", "#0079D3", 31_000_000),
    ("AskReddit", "Ask Reddit...", "#FF4500", 48_000_000),
    ("EarthPorn", "EarthPorn: Amazing images of light and landscape", "#2E7D32", 24_000_000),
    ("videos", "Videos", "#C62828", 27_000_000),
    ("programming", "programming", "#455A64", 6_300_000),
    ("Kotlin", "Kotlin", "#7F52FF", 94_000),
    ("aww", "A subreddit for cute and cuddly pictures", "#F9A825", 37_000_000),
    ("gaming", "Gaming", "#6A1B9A", 43_000_000),
    ("movies", "Movies", "#37474F", 34_000_000),
    ("science", "Science", "#00838F", 33_000_000),
    ("worldnews", "World News", "#1565C0", 41_000_000),
    ("zelda", "The Legend of Zelda", "#558B2F", 1_100_000),
    ("apple", "Apple", "#9E9E9E", 6_000_000),
    ("mildlyinteresting", "Mildly Interesting", "#EA0027", 24_000_000),
    ("Cooking", "Cooking", "#FF8717", 4_000_000),
    ("photography", "Photography", "#24A0ED", 5_000_000),
    ("books", "Books", "#8D6E63", 26_000_000),
    ("Music", "Music", "#E91E63", 34_000_000),
    ("winstonapp", "Winston", "#FFB300", 9_000),
]
SUBSCRIBED = [s[0] for s in SUBS[:-2]] + ["winstonapp"]
FAVORITES = {"Android", "foldables", "winstonapp"}
DYN = []


def sub_index(name):
    for i, s in enumerate(SUBS):
        if s[0].lower() == name.lower():
            return i
    for i, s in enumerate(DYN):
        if s.lower() == name.lower():
            return 50 + i
    DYN.append(name)
    return 50 + len(DYN) - 1


def sub_info(i):
    if i < len(SUBS):
        name, title, color, subs = SUBS[i]
    else:
        name = DYN[i - 50]
        title, color, subs = name, "#607D8B", 1234
    return name, title, color, subs


def sub_detail(i):
    name, title, color, _ = sub_info(i)
    icon = media(ICONS[i % len(ICONS)])
    return {"display_name": name, "icon_img": icon if i % 3 == 0 else "", "community_icon": icon if i % 3 != 0 else "",
            "key_color": color if i % 2 == 0 else "", "primary_color": color}


def sub_data(i):
    name, title, color, subs = sub_info(i)
    det = sub_detail(i)
    sid = f"s{i:03d}"
    return {
        "id": sid, "name": f"t5_{sid}", "display_name": name, "display_name_prefixed": f"r/{name}", "title": title,
        "public_description": f"The place for everything {name}. Be kind, stay on topic and have fun.",
        "description": (f"## Welcome to r/{name}\n\n**Rules in short**\n\n1. Be civil\n2. No spam\n3. Use [flair](https://www.reddit.com/r/{name}/wiki)"
                        "\n\n> Mock data served by the Winston test server.\n\n---\n\nRelated: r/Android, r/foldables, r/Kotlin"),
        "subscribers": subs, "active_user_count": max(3, subs // 900), "icon_img": det["icon_img"], "community_icon": det["community_icon"],
        "banner_background_image": media(PHOTOS[i % len(PHOTOS)]), "banner_img": "", "mobile_banner_image": "", "header_img": None,
        "key_color": det["key_color"], "primary_color": color, "banner_background_color": color, "over18": False,
        "user_is_subscriber": name in SUBSCRIBED, "user_has_favorited": name in FAVORITES, "user_is_moderator": name == "winstonapp",
        "created_utc": NOW - 86400 * 365 * (3 + i), "url": f"/r/{name}/", "subreddit_type": "public", "submission_type": "any",
        "allow_images": True, "allow_galleries": True, "allow_videos": True, "link_flair_enabled": True,
    }


AUTHORS = ["androiddev_amy", "foldfan", "kotlin_kat", "pixel_pete", "hinge_hunter", "compose_carl", "dual_screen_dana",
           "tabletop_tom", "mochi_the_cat", "night_owl_nia", "snoo_lover", "throwaway_4521"]


def author_full(name):
    return f"t2_{h(name) % 10**8:08d}"


TITLES = {
    "self": ["What's your favourite thing about using a foldable every day?", "PSA: you can drag a link from one pane to the other",
             "Weekly discussion thread: show us your home screen", "Is it just me or did the crease get better this year?"],
    "image": ["Sunset over the hills from my balcony", "Found this little guy in the garden this morning", "My desk setup after 3 years of tweaking",
              "The colours on this wall are unreal"],
    "gallery": ["A few shots from my trip to the coast", "Every wallpaper from the new update, in one gallery", "Before and after: restoring a 1970s radio"],
    "video": ["Time-lapse of the fold animation at 240fps", "Testing the hinge 200,000 times (robot cam)", "How the new tabletop mode works, in 8 seconds"],
    "gif": ["Infinite zoom into the Mandelbrot set", "This loop is oddly satisfying"],
    "link": ["Google publishes new guidance for foldable and large-screen apps", "Jetpack WindowManager 1.4 adds new posture APIs",
             "Study: people who use tablets read longer articles"],
    "youtube": ["Never gonna give you up (4K remaster)", "The definitive foldable review of the year"],
    "long": ["[Guide] Making your app great on foldables: a complete checklist", "I tracked every app I used for a month. Here is what I learned"],
    "redditlink": ["Follow-up to yesterday's thread about the hinge", "Someone already asked this, but the answers were great"],
    "crosspost": ["Crossposting this here because you'll appreciate it", "Saw this on another sub and had to share"],
    "portrait": ["Vertical panorama of a waterfall I hiked to", "Phone wallpaper I made (1000x1400)"],
    "nsfw": ["Graphic surgery photo (tagged NSFW, it's just a knee)", "NSFW: don't open this at work (it's a spreadsheet)"],
    "spoiler": ["The ending of the season finale explained", "That twist in chapter 12 (spoilers!)"],
}
TYPES = ["image", "self", "gallery", "video", "link", "youtube", "portrait", "long", "gif", "redditlink", "crosspost", "nsfw", "spoiler", "self"]

SELF_TEXT = [
    "I've been using one for about six months now and the thing I love most is **reading** in book mode. "
    "Comics, long articles, even recipes. What about you?\n\nBonus question: do you use the outer screen much?",
    "Small tip: when you have a post open on the right, the feed on the left keeps its scroll position. "
    "Took me weeks to notice.\n\n* Works in the subreddit list too\n* And in your inbox",
    "Drop your screenshots below. Rules:\n\n1. One image per comment\n2. Say which launcher you use\n3. Be nice",
    "Hard to say for sure, but under the light it's *much* less visible. Has anyone compared side by side?",
]
LONG_TEXT = """# The checklist

Large screens are not just *big phones*. Here's what I test on every release:

## Layout

1. **Two panes** when the window is wide enough (840dp+), list on the left and detail on the right
2. Respect the **hinge**: never put a button under it
3. Handle *tabletop* posture: media on top, controls on the bottom

## Code

```kotlin
val info = WindowInfoTracker.getOrCreate(activity)
    .windowLayoutInfo(activity)
    .collectAsState(null)
```

## Results

| Device | Before | After |
|---|---|---|
| Pixel Fold | 2.1 | 4.6 |
| Galaxy Z Fold | 2.4 | 4.7 |
| Tablet | 3.0 | 4.8 |

> Users notice when an app just stretches. They notice even more when it doesn't.

Spoiler for the impatient: >!it took two weekends!<. Thanks to u/compose_carl and everyone in r/Kotlin.

~~Old advice: lock to portrait~~. Read more on [the official docs](https://developer.android.com/guide/topics/large-screens/learn-about-foldables).

---

E=mc^2 and other ^(superscripts) work too.
"""

COMMENT_BODIES = [
    "This is the kind of post I come here for. Thanks for sharing!",
    "Came here to say this. **Exactly** this.",
    "> the crease got better\n\nIt really did. I stopped noticing it after a week.",
    "Counterpoint: I've had mine for two years and the hinge still feels brand new. YMMV.",
    "Source? I'd love to read more about it.\n\nEdit: found it, [here](https://developer.android.com/develop/ui/compose/layouts/adaptive) for anyone else.",
    "Mine does this too, and I have no idea why. Restarting fixes it for a day or so.",
    "Honestly the best part is the tabletop mode for video calls.",
    "Spoiler for anyone who hasn't seen it: >!the cat was the narrator all along!<",
    "I wrote a tiny script for this:\n\n    adb shell am start -a android.intent.action.VIEW -d https://reddit.com/r/foldables\n\nworks every time.",
    "Lol",
    "Can confirm, happened to me yesterday",
    "1. Open settings\n2. Display\n3. Turn off *that one toggle*\n\nThat's it.",
    "This comment has a really long body because some people like to write essays in the comments, and the app should wrap it "
    "nicely across multiple lines without clipping anything, even on the narrow outer display of a folded phone. "
    "It should also look good when the comment is deeply nested and there is not much horizontal room left.",
]


def make_post(pid, title_prefix=None, saved=None):
    m = re.match(r"m(\d{4})(\d{2,3})$", pid)
    if not m:
        n, s = h(pid) % 9000, 0
    else:
        n, s = int(m.group(1)), int(m.group(2))
    rng = random.Random(n * 1000 + s)
    kind = TYPES[n % len(TYPES)]
    sub, _, _, _ = sub_info(s)
    author = AUTHORS[(n + s) % len(AUTHORS)]
    titles = TITLES.get(kind, TITLES["self"])
    title = titles[(n // len(TYPES)) % len(titles)]
    if title_prefix:
        title = f"{title_prefix}: {title}"
    slug = re.sub(r"[^a-z0-9]+", "_", title.lower()).strip("_")[:50]
    permalink = f"/r/{sub}/comments/{pid}/{slug}/"
    score = int(rng.paretovariate(1.2) * 40) % 48000
    post = {
        "id": pid, "name": f"t3_{pid}", "title": title, "subreddit": sub, "subreddit_id": f"t5_s{s:03d}",
        "subreddit_name_prefixed": f"r/{sub}", "author": author, "author_fullname": author_full(author),
        "author_flair_text": "Pixel Fold" if n % 4 == 0 else None,
        "created_utc": NOW - n * 1700 - rng.randint(0, 900), "score": score, "ups": score, "downs": 0,
        "upvote_ratio": round(rng.uniform(0.55, 0.99), 2), "num_comments": rng.randint(0, 900) if n % 9 else 0,
        "likes": True if n % 7 == 1 else (False if n % 11 == 2 else None), "saved": bool(saved) if saved is not None else n % 13 == 3,
        "hidden": False, "clicked": False, "visited": False, "over_18": kind == "nsfw", "spoiler": kind == "spoiler",
        "stickied": False, "pinned": False, "locked": n % 17 == 5, "archived": False, "is_self": kind in ("self", "long", "spoiler"),
        "is_video": kind in ("video", "gif"), "selftext": "", "url": BASE + permalink, "domain": f"self.{sub}", "permalink": permalink,
        "thumbnail": "self", "edited": False, "gilded": 0, "total_awards_received": 0, "num_crossposts": 0,
        "sr_detail": sub_detail(s), "suggested_sort": None, "distinguished": None,
        "link_flair_text": None, "link_flair_background_color": "", "link_flair_text_color": "dark", "link_flair_richtext": [],
    }
    if n % 5 == 0:
        flair = [("Discussion", "#FF4500", "light"), ("News", "#0079D3", "light"), ("Question", "#FFD635", "dark"), ("Tip", "#46D160", "dark")][(n // 5) % 4]
        post.update({"link_flair_text": flair[0], "link_flair_background_color": flair[1], "link_flair_text_color": flair[2],
                     "link_flair_template_id": f"flair-{flair[0].lower()}", "link_flair_richtext": [{"e": "text", "t": flair[0]}]})

    def preview_for(photo, pid_=pid):
        w, hh = PHOTO_DIMS[photo]
        res = [{"url": media(photo) + f"?width={rw}", "width": rw, "height": int(hh * rw / w)} for rw in (108, 216, 320, 640, 960, 1080) if rw < w]
        return {"images": [{"source": {"url": media(photo), "width": w, "height": hh}, "resolutions": res, "variants": {}, "id": f"img{pid_}"}], "enabled": True}

    if kind == "self" or kind == "spoiler":
        post["selftext"] = SELF_TEXT[n % len(SELF_TEXT)]
        if kind == "spoiler":
            post["selftext"] = "So in the end, >!the butler did it!<. Discuss below, and please tag your spoilers."
    elif kind == "long":
        post["selftext"] = LONG_TEXT
        post["edited"] = NOW - n * 1700 + 600
    elif kind in ("image", "portrait", "nsfw"):
        photo = "photo2.jpg" if kind == "portrait" else PHOTOS[(n + s) % len(PHOTOS)]
        w, hh = PHOTO_DIMS[photo]
        post.update({"url": media(photo), "domain": "i.redd.it", "post_hint": "image", "preview": preview_for(photo),
                     "thumbnail": "nsfw" if kind == "nsfw" else media(photo), "thumbnail_width": 140, "thumbnail_height": int(140 * hh / w)})
    elif kind == "gallery":
        count = 2 + n % 5
        items, meta = [], {}
        for k in range(count):
            photo = PHOTOS[(n + k) % len(PHOTOS)]
            w, hh = PHOTO_DIMS[photo]
            mid = f"g{pid}{k}"
            items.append({"media_id": mid, "id": 1000 + k, **({"caption": f"Photo {k + 1} of {count}"} if k % 2 == 0 else {})})
            meta[mid] = {"status": "valid", "e": "Image", "m": "image/jpg", "id": mid, "s": {"u": media(photo), "x": w, "y": hh},
                         "p": [{"u": media(photo) + f"?width={rw}", "x": rw, "y": int(hh * rw / w)} for rw in (108, 320, 640, 960) if rw < w]}
        post.update({"url": f"https://www.reddit.com/gallery/{pid}", "url_overridden_by_dest": f"https://www.reddit.com/gallery/{pid}",
                     "domain": "reddit.com", "is_gallery": True, "gallery_data": {"items": items}, "media_metadata": meta,
                     "thumbnail": media(PHOTOS[n % len(PHOTOS)]), "thumbnail_width": 140, "thumbnail_height": 105})
    elif kind in ("video", "gif"):
        gif = kind == "gif"
        rv = {"fallback_url": media("gif.mp4" if gif else "video.mp4"), "hls_url": None if gif else media("hls/HLSPlaylist.m3u8"),
              "dash_url": None, "height": 640 if gif else 720, "width": 640 if gif else 1280, "duration": 3 if gif else 8, "is_gif": gif,
              "scrubber_media_url": media("gif.mp4" if gif else "video.mp4")}
        thumb = "gif_thumb.jpg" if gif else "video_thumb.jpg"
        post.update({"url": f"https://v.redd.it/v{pid}", "domain": "v.redd.it", "post_hint": "hosted:video", "media": {"reddit_video": rv},
                     "secure_media": {"reddit_video": rv}, "thumbnail": media(thumb), "thumbnail_width": 140, "thumbnail_height": 79,
                     "preview": {"images": [{"source": {"url": media(thumb), "width": rv["width"], "height": rv["height"]}, "resolutions": [], "variants": {}, "id": f"vid{pid}"}], "enabled": False}})
    elif kind == "link":
        post.update({"url": "https://developer.android.com/guide/topics/large-screens/learn-about-foldables", "domain": "developer.android.com",
                     "post_hint": "link", "preview": preview_for("photo3.jpg"), "thumbnail": media("icon5.jpg"), "thumbnail_width": 140, "thumbnail_height": 140})
    elif kind == "youtube":
        oembed = {"provider_name": "YouTube", "provider_url": "https://www.youtube.com/", "title": title, "type": "video",
                  "html": '<iframe width="356" height="200" src="https://www.youtube.com/embed/dQw4w9WgXcQ?feature=oembed&enablejsapi=1" frameborder="0" allowfullscreen></iframe>',
                  "thumbnail_url": media("photo5.jpg"), "thumbnail_width": 480, "thumbnail_height": 360, "author_name": "Rick Astley", "width": 356, "height": 200}
        post.update({"url": "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "domain": "youtube.com", "post_hint": "rich:video",
                     "media": {"type": "youtube.com", "oembed": oembed}, "secure_media": {"type": "youtube.com", "oembed": oembed},
                     "preview": preview_for("photo5.jpg"), "thumbnail": media("photo5.jpg"), "thumbnail_width": 140, "thumbnail_height": 105})
    elif kind == "redditlink":
        target = f"m{(n + 1) % 9000:04d}{s:02d}"
        post.update({"url": f"https://www.reddit.com/r/{sub}/comments/{target}/previous_thread/", "domain": "reddit.com", "post_hint": "link",
                     "thumbnail": "default"})
    elif kind == "crosspost":
        parent_id = f"m{(n // len(TYPES)) * len(TYPES):04d}{(s + 3) % len(SUBS):02d}"  # an image post in another sub
        parent = make_post(parent_id)
        post.update({"crosspost_parent_list": [parent], "crosspost_parent": parent["name"], "url": parent["permalink"], "domain": "self." + parent["subreddit"],
                     "thumbnail": parent.get("thumbnail"), "preview": parent.get("preview"), "post_hint": parent.get("post_hint")})
        post["num_crossposts"] = 0
    return post


def listing(children, after=None):
    return {"kind": "Listing", "data": {"after": after, "before": None, "dist": len(children), "children": children}}


def thing(kind, data):
    return {"kind": kind, "data": data}


def feed(feed_key, sub_name, q, title_prefix=None):
    after = (q.get("after") or [None])[0]
    sort = (q.get("sort") or [""])[0]
    limit = int((q.get("limit") or [str(PAGE)])[0])
    limit = max(1, min(limit, 25))
    page = 0
    if after:
        m = re.match(r"t3_m(\d{4})(\d{2,3})$", after)
        page = (int(m.group(1)) % 1000) // 25 + 1 if m else 1
    if page >= PAGES:
        return listing([], None)
    feed_base = (h(feed_key + sort) % 7) * 1000
    posts = []
    for i in range(limit):
        n = feed_base + page * 25 + i
        if sub_name:
            s = sub_index(sub_name)
        else:
            s = (n * 7 + i) % len(SUBS)
        pid = f"m{n % 10000:04d}{s:02d}"
        p = make_post(pid, title_prefix)
        if sub_name and page == 0 and i == 0:
            p["stickied"] = True
            p["distinguished"] = "moderator"
            p["title"] = f"Welcome to r/{sub_name}! Read the rules before posting"
        posts.append(thing("t3", p))
    last = posts[-1]["data"]["name"] if posts else None
    return listing(posts, last if page + 1 < PAGES else None)


# ---------------- comments ----------------

def comment(cid, pid, parent, depth, idx, post_author, sub, rng, replies=None, **over):
    author = AUTHORS[(idx * 5 + depth) % len(AUTHORS)]
    body = COMMENT_BODIES[(idx + depth * 3) % len(COMMENT_BODIES)]
    score = max(1, int(rng.paretovariate(1.5) * 5) - depth)
    c = {
        "id": cid, "name": f"t1_{cid}", "author": author, "author_fullname": author_full(author),
        "author_flair_text": "Fold 5" if idx % 6 == 1 else None, "body": body, "created_utc": NOW - 3600 * 5 + idx * 97 + depth * 300,
        "score": score, "ups": score, "likes": True if (idx + depth) % 9 == 4 else None, "saved": (idx + depth) % 15 == 7, "score_hidden": False,
        "stickied": False, "locked": False, "archived": False, "distinguished": None, "is_submitter": False, "edited": False,
        "depth": depth, "parent_id": parent, "link_id": f"t3_{pid}", "subreddit": sub, "subreddit_id": "t5_x",
        "subreddit_name_prefixed": f"r/{sub}", "permalink": f"/r/{sub}/comments/{pid}/x/{cid}/", "replies": "",
        "collapsed": False, "collapsed_reason": None, "controversiality": 0, "gilded": 0,
    }
    c.update(over)
    if replies:
        c["replies"] = listing(replies)
    return c


def build_tree(pid):
    post = make_post(pid)
    sub = post["subreddit"]
    rng = random.Random(h(pid))
    cnt = [0]

    def nid():
        cnt[0] += 1
        return f"c{pid[1:]}{cnt[0]:03d}"

    def branch(parent, depth, idx, max_depth, width):
        cid = nid()
        kids = []
        if depth < max_depth:
            for j in range(width if depth < 2 else 1):
                kids.append(thing("t1", branch(f"t1_{cid}", depth + 1, idx * 3 + j + 1, max_depth, max(1, width - 1))))
        return comment(cid, pid, parent, depth, idx, post["author"], sub, rng, kids)

    top = []
    top.append(thing("t1", comment(nid(), pid, f"t3_{pid}", 0, 0, post["author"], sub, rng, None, author="AutoModerator",
                                   author_fullname="t2_6l4z3", stickied=True, distinguished="moderator",
                                   body="Thanks for posting to r/" + sub + "! Please remember the rules.\n\n*I am a bot, and this action was performed automatically.*")))
    for i in range(1, 10):
        depth = [3, 1, 4, 0, 2, 5, 1, 2, 3][i - 1]
        c = branch(f"t3_{pid}", 0, i, depth, 2)
        if i == 2:
            c.update({"author": post["author"], "author_fullname": post["author_fullname"], "is_submitter": True,
                      "body": "OP here. Thanks everyone for the kind words!"})
        if i == 3:
            c.update({"author": "[deleted]", "body": "[deleted]", "author_fullname": None})
        if i == 4:
            c.update({"author": ME, "author_fullname": author_full(ME), "body": "This is my own comment, so I can **edit** or delete it.",
                      "edited": NOW - 600})
        if i == 5:
            # nested "load more" inside a thread
            more_children = [f"y{c['id'][1:]}z{k}" for k in range(4)]
            c["replies"] = listing([thing("more", {"count": 4, "name": f"t1_{more_children[0]}", "id": more_children[0], "parent_id": f"t1_{c['id']}",
                                                   "depth": 1, "children": more_children})])
        if i == 6:
            # a long chain that ends in "continue this thread"
            node = c
            for d in range(1, 9):
                child_id = nid()
                child = comment(child_id, pid, f"t1_{node['id']}", d, 20 + d, post["author"], sub, rng)
                node["replies"] = listing([thing("t1", child)])
                node = child
            node["replies"] = listing([thing("more", {"count": 0, "name": "t1__", "id": "_", "parent_id": f"t1_{node['id']}", "depth": 9, "children": []})])
        top.append(thing("t1", c))
    more = [f"x{pid[1:]}q{k}" for k in range(30)]
    top.append(thing("more", {"count": 37, "name": f"t1_{more[0]}", "id": more[0], "parent_id": f"t3_{pid}", "depth": 0, "children": more}))
    return post, top


def find_path(children, cid):
    for t in children:
        if t["kind"] != "t1":
            continue
        if t["data"]["id"] == cid:
            return [t]
        rep = t["data"].get("replies")
        if isinstance(rep, dict):
            sub = find_path(rep["data"]["children"], cid)
            if sub:
                return [t] + sub
    return None


def more_children(link_id, ids):
    pid = link_id.replace("t3_", "")
    post = make_post(pid)
    rng = random.Random(h(pid + ",".join(ids)))
    out = []
    for k, cid in enumerate(ids):
        if cid.startswith("y") and "z" in cid:
            parent = "t1_c" + cid[1:cid.index("z")]
            out.append(thing("t1", comment(cid, pid, parent, 1, 40 + k, post["author"], post["subreddit"], rng)))
        else:
            out.append(thing("t1", comment(cid, pid, link_id, 0, 60 + k, post["author"], post["subreddit"], rng)))
            if k % 4 == 0:  # one nested reply to exercise parent-id tree rebuilding
                rid = cid + "r"
                out.append(thing("t1", comment(rid, pid, f"t1_{cid}", 1, 61 + k, post["author"], post["subreddit"], rng)))
    return {"json": {"errors": [], "data": {"things": out}}}


# ---------------- users / inbox / multis ----------------

def user_data(name):
    i = h(name) % len(ICONS)
    return {"id": author_full(name)[3:], "name": name, "icon_img": media(ICONS[i]), "snoovatar_img": "", "total_karma": 1000 + h(name) % 90000,
            "link_karma": 300 + h(name) % 30000, "comment_karma": 700 + h(name) % 60000, "awarder_karma": 0, "awardee_karma": 12,
            "created_utc": NOW - 86400 * (400 + h(name) % 3000), "is_gold": False, "is_mod": name == ME, "is_employee": False,
            "has_verified_email": True, "is_suspended": False, "accept_followers": True, "is_friend": False,
            "subreddit": {"display_name": f"u_{name}", "title": name.replace("_", " ").title(), "public_description": f"Hi, I'm {name}. I like foldables and cats.",
                          "icon_img": media(ICONS[i]), "banner_img": media(PHOTOS[i % len(PHOTOS)]), "subscribers": 10 + h(name) % 900, "over18": False}}


def me_data():
    d = user_data(ME)
    d.update({"inbox_count": 3, "has_mail": True})
    return d


def user_content(name, kind, q):
    after = (q.get("after") or [None])[0]
    page = 0 if not after else int(after.split("_p")[-1]) if "_p" in after else 1
    items = []
    for i in range(15):
        n = 300 + page * 15 + i + h(name) % 50
        pid = f"m{n:04d}{(n * 3) % len(SUBS):02d}"
        if kind in ("comments",) or (kind in ("overview", "saved", "upvoted") and i % 2 == 1):
            post = make_post(pid)
            cid = f"u{n:04d}{i:02d}"
            rng = random.Random(n)
            c = comment(cid, pid, f"t3_{pid}", 0, i, post["author"], post["subreddit"], rng, None, author=name, author_fullname=author_full(name),
                        link_title=post["title"], link_permalink=BASE + post["permalink"], link_author=post["author"],
                        link_url=post["url"], num_comments=post["num_comments"], saved=kind == "saved")
            items.append(thing("t1", c))
        else:
            p = make_post(pid, saved=True if kind == "saved" else None)
            if kind in ("submitted", "overview"):
                p["author"], p["author_fullname"] = name, author_full(name)
            if kind == "upvoted":
                p["likes"] = True
            items.append(thing("t3", p))
    return listing(items, f"t3_m_p{page + 1}" if page < 2 else None)


def inbox():
    msgs = []
    for i in range(10):
        pid = f"m{400 + i:04d}{i % len(SUBS):02d}"
        post = make_post(pid)
        author = AUTHORS[i % len(AUTHORS)]
        if i in (3, 7):
            msgs.append(thing("t4", {"id": f"pm{i}", "name": f"t4_pm{i}", "author": author, "subject": ["Hello from a mock", "Quick question about your post"][i % 2],
                                    "body": "Hey! Just wanted to say your foldable guide helped me a lot. **Thanks!**", "created_utc": NOW - i * 5400,
                                    "new": i < 4, "was_comment": False, "context": "", "dest": ME, "parent_id": None, "first_message_name": None,
                                    "type": "unknown", "distinguished": None}))
            continue
        kind = "comment_reply" if i % 3 else "post_reply"
        if i == 5:
            kind = "username_mention"
        cid = f"i{i:03d}"
        msgs.append(thing("t1", {"id": cid, "name": f"t1_{cid}", "author": author, "subject": {"comment_reply": "comment reply", "post_reply": "post reply",
                                                                                              "username_mention": "username mention"}[kind],
                                "body": COMMENT_BODIES[i % len(COMMENT_BODIES)] + ("" if kind != "username_mention" else f"\n\nping u/{ME}"),
                                "created_utc": NOW - i * 5400, "new": i < 4, "was_comment": True,
                                "context": f"/r/{post['subreddit']}/comments/{pid}/x/{cid}/?context=3", "link_title": post["title"],
                                "subreddit": post["subreddit"], "subreddit_name_prefixed": f"r/{post['subreddit']}", "dest": ME,
                                "parent_id": f"t3_{pid}" if kind == "post_reply" else f"t1_c{pid[1:]}004", "type": kind, "likes": None,
                                "score": 3 + i, "num_comments": post["num_comments"], "sr_detail": post["sr_detail"]}))
    return listing(msgs, None)


def multis():
    def multi(name, display, color, subs, icon):
        return {"kind": "LabeledMulti", "data": {
            "name": name, "display_name": display, "path": f"/user/{ME}/m/{name}", "icon_url": media(icon), "key_color": color,
            "subreddits": [{"name": s, "data": sub_data(sub_index(s))} for s in subs], "description_md": f"My {display.lower()} feed",
            "visibility": "private", "can_edit": True, "num_subscribers": 0, "created_utc": NOW - 86400 * 40, "owner": ME, "over18": False}}
    return [multi("phones", "Phones", "#3DDC84", ["Android", "foldables", "apple"], "icon7.jpg"),
            multi("chill", "Chill", "#F9A825", ["aww", "EarthPorn", "pics", "photography"], "icon12.jpg"),
            multi("dev", "Dev stuff", "#7F52FF", ["programming", "Kotlin", "Android"], "icon20.jpg")]


def find_multi(path):
    for m in multis():
        if m["data"]["path"].rstrip("/").lower() == path.rstrip("/").lower():
            return m
    return None


# ---------------- HTTP ----------------

class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stdout.write("%s %s\n" % (self.command, fmt % args))
        sys.stdout.flush()

    def send_json(self, obj, code=200):
        body = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=UTF-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def read_form(self):
        length = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(length).decode() if length else ""
        return {k: v[0] for k, v in parse_qs(raw).items()}

    def serve_file(self, rel):
        path = os.path.normpath(os.path.join(MEDIA, rel))
        if not path.startswith(MEDIA) or not os.path.isfile(path):
            return self.send_json({"error": 404}, 404)
        size = os.path.getsize(path)
        ctype = {"jpg": "image/jpeg", "mp4": "video/mp4", "m3u8": "application/vnd.apple.mpegurl", "ts": "video/mp2t"}.get(path.rsplit(".", 1)[-1], "application/octet-stream")
        start, end = 0, size - 1
        rng = self.headers.get("Range")
        code = 200
        if rng and rng.startswith("bytes="):
            a, _, b = rng[6:].partition("-")
            start = int(a) if a else 0
            end = int(b) if b else size - 1
            code = 206
        with open(path, "rb") as f:
            f.seek(start)
            data = f.read(end - start + 1)
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(len(data)))
        if code == 206:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.send_header("Cache-Control", "max-age=3600")
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(data)

    def do_HEAD(self):
        self.do_GET()

    def do_GET(self):
        u = urlparse(self.path)
        p = u.path
        q = parse_qs(u.query)
        if p.startswith("/media/"):
            return self.serve_file(p[len("/media/"):])
        p = re.sub(r"\.json$", "", p)
        if p != "/":
            p = p.rstrip("/")

        if p in ("/api/v1/authorize.compact", "/api/v1/authorize"):
            redirect = q.get("redirect_uri", ["winstonapp://auth-success"])[0]
            loc = redirect + "?" + urlencode({"state": q.get("state", [""])[0], "code": "mockcode"})
            self.send_response(302)
            self.send_header("Location", loc)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        if p == "/api/v1/me":
            return self.send_json(me_data())
        if p == "/subreddits/mine/subscriber":
            return self.send_json(listing([thing("t5", sub_data(sub_index(n))) for n in SUBSCRIBED]))
        if p == "/api/multi/mine":
            return self.send_json(multis())
        m = re.match(r"^/api/multi(/user/[^/]+/m/[^/]+)$", p)
        if m:
            mm = find_multi(m.group(1))
            return self.send_json(mm if mm else {"error": 404}, 200 if mm else 404)
        if p == "/api/user_data_by_account_ids":
            ids = q.get("ids", [""])[0].split(",")
            return self.send_json({i: {"name": AUTHORS[h(i) % len(AUTHORS)], "profile_img": media(ICONS[h(i) % len(ICONS)]), "created_utc": NOW - 9e7,
                                       "link_karma": 10, "comment_karma": 20, "profile_over_18": False} for i in ids if i})
        if p == "/api/info":
            ids = q.get("id", [""])[0].split(",")
            return self.send_json(listing([thing("t3", make_post(i[3:])) for i in ids if i.startswith("t3_")]))
        if p == "/api/morechildren":
            return self.send_json(more_children(q.get("link_id", [""])[0], q.get("children", [""])[0].split(",")))
        if p == "/message/inbox" or p.startswith("/message/"):
            return self.send_json(inbox())
        if p == "/subreddits/search":
            query = q.get("q", [""])[0].lower()
            hits = [i for i, s in enumerate(SUBS) if query in s[0].lower() or query in s[1].lower()] or [sub_index(query or "mock")]
            return self.send_json(listing([thing("t5", sub_data(i)) for i in hits]))
        if p == "/users/search":
            query = q.get("q", [""])[0]
            names = [a for a in AUTHORS if query.lower() in a] or [f"{query}_fan", f"real_{query}", f"{query}2026"]
            return self.send_json(listing([thing("t2", user_data(n)) for n in names[:6]]))
        m = re.match(r"^/user/([^/]+)/about$", p)
        if m:
            return self.send_json(thing("t2", user_data(m.group(1))))
        m = re.match(r"^/user/([^/]+)/(overview|submitted|comments|saved|upvoted|downvoted|hidden|gilded)$", p)
        if m:
            return self.send_json(user_content(m.group(1), m.group(2), q))
        m = re.match(r"^/r/([^/]+)/about$", p)
        if m:
            return self.send_json(thing("t5", sub_data(sub_index(m.group(1)))))
        m = re.match(r"^/r/([^/]+)/about/rules$", p)
        if m:
            rules = [("Be civil", "Treat others with respect. No personal attacks, harassment or hate."),
                     ("Stay on topic", f"Posts must be related to r/{m.group(1)}."),
                     ("No spam or self-promotion", "Limit self-promotion to 10% of your activity."),
                     ("Use spoiler tags", "Tag spoilers with >!this!< for at least a week after release.")]
            return self.send_json({"rules": [{"kind": "all", "short_name": a, "description": b, "violation_reason": a, "created_utc": NOW - 9e6, "priority": i}
                                             for i, (a, b) in enumerate(rules)], "site_rules": ["Spam", "Personal and confidential information"]})
        m = re.match(r"^/r/([^/]+)/api/link_flair_v2$", p)
        if m:
            return self.send_json([{"id": f"flair-{t.lower()}", "type": "text", "text": t, "text_editable": False, "text_color": c, "background_color": bg,
                                    "mod_only": False, "css_class": ""} for t, bg, c in [("Discussion", "#FF4500", "light"), ("News", "#0079D3", "light"),
                                                                                         ("Question", "#FFD635", "dark"), ("Tip", "#46D160", "dark")]])
        m = re.match(r"^(?:/r/[^/]+)?/comments/([a-z0-9]+)(?:/[^/]*)?(?:/comment/([a-z0-9]+)|/([a-z0-9]+))?$", p)
        if m:
            pid, focus = m.group(1), m.group(2) or m.group(3)
            if focus == "x":
                focus = None
            post, top = build_tree(pid)
            if focus:
                path = find_path(top, focus)
                if path:
                    root = json.loads(json.dumps(path[0]))
                    top = [root]
                else:
                    post2 = make_post(pid)
                    top = [thing("t1", comment(focus, pid, f"t3_{pid}", 0, 3, post2["author"], post2["subreddit"], random.Random(1)))]
            return self.send_json([listing([thing("t3", post)]), listing(top)])
        # search
        m = re.match(r"^(/r/[^/]+|/user/[^/]+/m/[^/]+)?/search$", p)
        if m:
            sub = m.group(1)[3:] if m.group(1) and m.group(1).startswith("/r/") else None
            return self.send_json(feed("search" + (sub or "") + q.get("q", [""])[0], sub, q, title_prefix=q.get("q", [""])[0]))
        # feeds
        m = re.match(r"^/r/([^/]+)(?:/(best|hot|new|top|rising|controversial))?$", p)
        if m:
            name = m.group(1)
            if name.lower() in ("popular", "all") or "+" in name:
                return self.send_json(feed(name.lower() + (m.group(2) or ""), None, q))
            return self.send_json(feed(name.lower() + (m.group(2) or ""), name, q))
        m = re.match(r"^/user/[^/]+/m/([^/]+)(?:/(best|hot|new|top|rising|controversial))?$", p)
        if m:
            mm = find_multi(f"/user/{ME}/m/{m.group(1)}")
            subs = [s["name"] for s in mm["data"]["subreddits"]] if mm else ["Android"]
            data = feed("multi" + m.group(1) + (m.group(2) or ""), None, q)
            for i, t in enumerate(data["data"]["children"]):
                s = sub_index(subs[i % len(subs)])
                t["data"].update({"subreddit": sub_info(s)[0], "subreddit_name_prefixed": "r/" + sub_info(s)[0], "sr_detail": sub_detail(s)})
            return self.send_json(data)
        if p in ("/", "/best", "/hot", "/new", "/top", "/rising", "/controversial"):
            return self.send_json(feed("home" + p, None, q))
        self.log_message("UNHANDLED GET %s", self.path)
        return self.send_json({"message": "Not Found", "error": 404}, 404)

    def do_POST(self):
        u = urlparse(self.path)
        p = re.sub(r"\.json$", "", u.path)
        form = self.read_form()
        if p == "/api/v1/access_token":
            return self.send_json({"access_token": "mock-access-" + str(int(time.time())), "token_type": "bearer", "expires_in": 86400,
                                   "refresh_token": "mock-refresh", "scope": "*"})
        if p in ("/api/comment", "/api/editusertext"):
            target = form.get("thing_id", "t3_m000000")
            text = form.get("text", "")
            if p == "/api/comment":
                cid = "n" + str(int(time.time() * 1000))[-8:]
                parent = target
            else:
                cid = target[3:]
                parent = None
            pid = None
            mm = re.match(r"t[13]_[a-z]?(\d{6,7})", target)
            if target.startswith("t3_"):
                pid = target[3:]
            elif mm:
                pid = "m" + mm.group(1)[:6]
            pid = pid or "m000000"
            post = make_post(pid)
            c = comment(cid, pid, parent or f"t3_{pid}", 0, 1, post["author"], post["subreddit"], random.Random(1), None,
                        author=ME, author_fullname=author_full(ME), body=text, score=1, likes=True, created_utc=time.time(),
                        edited=time.time() if p == "/api/editusertext" else False)
            return self.send_json({"json": {"errors": [], "data": {"things": [thing("t1", c)]}}})
        if p == "/api/submit":
            return self.send_json({"json": {"errors": [], "data": {"url": f"{BASE}/r/{form.get('sr', 'Android')}/comments/m999900/new_post/",
                                                                   "id": "m999900", "name": "t3_m999900"}}})
        if p in ("/api/compose", "/api/report", "/api/vote"):
            return self.send_json({"json": {"errors": []}})
        if p.startswith("/api/"):
            return self.send_json({})
        self.log_message("UNHANDLED POST %s", self.path)
        return self.send_json({"message": "Not Found", "error": 404}, 404)

    def do_PUT(self):
        u = urlparse(self.path)
        self.read_form()
        m = re.match(r"^/api/multi(/user/[^/]+/m/[^/]+)", u.path)
        mm = find_multi(m.group(1)) if m else None
        return self.send_json(mm or {"kind": "LabeledMulti", "data": {"name": "new", "display_name": "New", "path": m.group(1) if m else "/"}})

    def do_DELETE(self):
        self.read_form()
        return self.send_json({})


if __name__ == "__main__":
    print(f"Mock Reddit on {BASE}", flush=True)
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
