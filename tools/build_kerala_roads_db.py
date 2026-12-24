#!/usr/bin/env python3
"""
Builds the permanent offline Kerala classified roads & municipalities SQLite DB
at `app/src/main/assets/kerala_roads.db` using ONLY Python standard library.

Sources:
  1. Overpass API (split into Kerala latitude bbox tiles, querying strictly
     motorway|trunk|primary|secondary|tertiary and administrative municipalities).
  2. Automatic fallback (or explicit --pbf) to Geofabrik's South India OSM PBF
     extract (`southern-zone-latest.osm.pbf`) decoded in pure Python stdlib.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sqlite3
import struct
import sys
import time
import urllib.parse
import urllib.request
import zlib
from pathlib import Path
from typing import Dict, Iterable, List, Optional, Sequence, Set, Tuple

OVERPASS_ENDPOINTS = [
    "https://overpass.openstreetmap.fr/api/interpreter",
    "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
    "https://overpass-api.de/api/interpreter",
]
GEOFABRIK_SOUTH_INDIA_PBF = (
    "https://download.geofabrik.de/asia/india/southern-zone-latest.osm.pbf"
)

CLASSIFIED_HIGHWAYS = {"motorway", "trunk", "primary", "secondary", "tertiary"}
MAJOR_DIVIDED_HIGHWAYS = {"motorway", "trunk", "primary"}

# Approximate Kerala envelope for fast prefiltering before state polygon check
KL_MIN_LAT = 8.17
KL_MAX_LAT = 12.82
KL_MIN_LON = 74.84
KL_MAX_LON = 77.45

# Compact land-hugging Kerala tiles so Overpass queries finish in ~1-5 s each
KERALA_TILES = [
    ("TVM-South", 8.17, 76.75, 8.65, 77.38),
    ("TVM-Kollam", 8.65, 76.45, 9.15, 77.30),
    ("Alappuzha-PTA-W", 9.15, 76.25, 9.65, 76.75),
    ("PTA-Idukki-E", 9.15, 76.75, 9.65, 77.40),
    ("Alappuzha-Kottayam-W", 9.65, 76.20, 10.10, 76.75),
    ("Idukki-Munnar-E", 9.65, 76.75, 10.25, 77.45),
    ("Ernakulam-Thrissur-W", 10.10, 75.95, 10.60, 76.50),
    ("Ernakulam-Idukki-C", 10.10, 76.50, 10.60, 77.35),
    ("Thrissur-Palakkad-W", 10.60, 75.80, 11.10, 76.45),
    ("Palakkad-E", 10.60, 76.45, 11.10, 76.95),
    ("Malappuram-CLT-S", 11.10, 75.65, 11.60, 76.25),
    ("Wayanad-S", 11.10, 76.25, 11.65, 76.60),
    ("CLT-Kannur-W", 11.60, 75.35, 12.10, 75.95),
    ("Wayanad-N", 11.60, 75.95, 12.05, 76.45),
    ("Kannur-N", 12.10, 75.05, 12.50, 75.85),
    ("Kasaragod", 12.50, 74.84, 12.82, 75.60),
]

KERALA_MUNI_BANDS = [
    ("KL-South", 8.17, 76.40, 9.20, 77.35),
    ("KL-SouthCentral", 9.20, 76.20, 10.05, 77.35),
    ("KL-Central", 10.05, 75.95, 10.95, 77.30),
    ("KL-NorthCentral", 10.95, 75.55, 11.80, 76.60),
    ("KL-North", 11.80, 74.84, 12.82, 76.20),
]

KERALA_URBAN_LOCAL_BODIES = {
    "thiruvananthapuram", "trivandrum", "kollam", "kochi", "cochin", "thrissur",
    "kozhikode", "calicut", "kannur", "attingal", "nedumangad", "neyyattinkara",
    "varkala", "karunagappally", "kottarakkara", "paravur", "punalur", "adoor",
    "pandalam", "pathanamthitta", "thiruvalla", "alappuzha", "alleppey", "chengannur",
    "cherthala", "haripad", "kayamkulam", "mavelikkara", "changanassery", "erattupetta",
    "ettumanoor", "kottayam", "pala", "vaikom", "kattappana", "thodupuzha",
    "aluva", "angamaly", "eloor", "kalamassery", "kothamangalam", "koothattukulam",
    "maradu", "muvattupuzha", "north paravur", "perumbavoor", "piravom",
    "thrikkakara", "thrippunithura", "tripunithura", "chalakudy", "chavakkad",
    "guruvayur", "irinjalakuda", "kodungallur", "kunnamkulam", "wadakkanchery",
    "chittur-thathamangalam", "chittur", "cherpulassery", "mannarkkad", "ottapalam",
    "ottappalam", "palakkad", "pattambi", "shoranur", "kondotty", "kottakkal",
    "malappuram", "manjeri", "nilambur", "parappanangadi", "perinthalmanna",
    "ponnani", "tanur", "tirur", "tirurangadi", "valanchery", "feroke", "koduvally",
    "koyilandy", "mukkam", "payyoli", "ramanattukara", "vadakara", "kalpetta",
    "mananthavady", "sulthan bathery", "anthoor", "iritty", "koothuparamba",
    "mattannur", "panoor", "payyanur", "payyannur", "sreekandapuram", "taliparamba",
    "thalassery", "kanhangad", "kasaragod", "nileshwaram",
}

REF_REGEX = re.compile(r"^(NH|SH)[\s-]*(\d+[A-Z]?)$", re.IGNORECASE)
MAXSPEED_REGEX = re.compile(r"^(\d{2,3})(?:\s*km/?h)?$", re.IGNORECASE)

MUNICIPAL_POSITIVE_KEYWORDS = (
    "corporation",
    "municipality",
    "municipal",
    "town panchayat",
)


def parse_highway_refs(raw_ref: Optional[str]) -> Optional[str]:
    if not raw_ref or not raw_ref.strip():
        return None
    normalized: List[str] = []
    for part in raw_ref.split(";"):
        m = REF_REGEX.match(part.strip().upper())
        if m:
            candidate = f"{m.group(1)} {m.group(2)}"
            if candidate not in normalized:
                normalized.append(candidate)
    if normalized:
        return normalized[0]
    return raw_ref.strip()


def parse_lanes_and_divided(tags: Dict[str, str]) -> Tuple[Optional[int], int]:
    highway = (tags.get("highway") or "").lower()
    raw_lanes = (tags.get("lanes") or "").strip()
    way_lanes: Optional[int] = None
    if raw_lanes.isdigit():
        val = int(raw_lanes)
        if 1 <= val <= 12:
            way_lanes = val

    oneway = (tags.get("oneway") or "").strip().lower() in {"yes", "true", "1", "-1"}
    dual_cw = (tags.get("dual_carriageway") or "").strip().lower() == "yes"
    divider_val = (tags.get("divider") or "").strip().lower()
    has_divider = "divider" in tags and divider_val not in {"no", "none", "false", ""}

    is_divided = dual_cw or has_divider or (
        oneway and (way_lanes or 0) >= 2 and highway in MAJOR_DIVIDED_HIGHWAYS
    )

    if is_divided and oneway and way_lanes in (2, 3):
        total_lanes: Optional[int] = way_lanes * 2
    else:
        total_lanes = way_lanes
    return total_lanes, (1 if is_divided else 0)


def parse_maxspeed(tags: Dict[str, str]) -> Optional[int]:
    raw = (tags.get("maxspeed") or "").strip()
    if not raw:
        return None
    m = MAXSPEED_REGEX.match(raw)
    if not m:
        return None
    val = int(m.group(1))
    return val if 10 <= val <= 140 else None


def is_kerala_municipality_relation(tags: Dict[str, str]) -> Tuple[bool, Optional[str], int]:
    boundary_type = tags.get("boundary")
    if boundary_type not in {"administrative", "local_authority"}:
        return False, None, 0
    lvl_str = (tags.get("admin_level") or "").strip()
    if lvl_str not in {"6", "7", "8"}:
        return False, None, 0
    lvl = int(lvl_str)

    name = (tags.get("name:en") or tags.get("name") or "").strip()
    if not name:
        return False, None, lvl

    meta = " ".join(
        filter(
            None,
            [
                name,
                tags.get("designation"),
                tags.get("local_authority"),
                tags.get("place"),
                tags.get("government"),
            ],
        )
    ).lower()

    if "grama panchayat" in meta or "gram panchayat" in meta or "block panchayat" in meta:
        return False, None, lvl

    clean_name = re.sub(
        r"\s+(Municipal\s+Corporation|Corporation|Municipality)$",
        "",
        name,
        flags=re.IGNORECASE,
    ).strip()

    has_muni_kw = any(kw in meta for kw in MUNICIPAL_POSITIVE_KEYWORDS)
    is_known_urban = clean_name.lower() in KERALA_URBAN_LOCAL_BODIES

    if lvl == 6 and not has_muni_kw:
        # In Kerala, admin_level=6 is Taluk/District, not municipality
        return False, None, lvl

    if has_muni_kw or (lvl == 8 and is_known_urban):
        return True, (clean_name or name), lvl

    return False, None, lvl


def point_in_ring(lat: float, lon: float, ring: Sequence[Sequence[float]]) -> bool:
    if len(ring) < 3:
        return False
    inside = False
    j = len(ring) - 1
    for i in range(len(ring)):
        yi, xi = ring[i][0], ring[i][1]
        yj, xj = ring[j][0], ring[j][1]
        if ((yi > lat) != (yj > lat)) and (
            lon < (xj - xi) * (lat - yi) / ((yj - yi) if (yj - yi) != 0 else 1e-12) + xi
        ):
            inside = not inside
        j = i
    return inside


def point_in_polygons(
    lat: float, lon: float, polygons: Sequence[Tuple[Tuple[float, float, float, float], List[List[float]]]]
) -> bool:
    for (min_la, max_la, min_lo, max_lo), ring in polygons:
        if min_la <= lat <= max_la and min_lo <= lon <= max_lo:
            if point_in_ring(lat, lon, ring):
                return True
    return False


def stitch_way_rings(way_coord_lists: List[List[Tuple[float, float]]]) -> List[List[List[float]]]:
    """Connect outer way segments into closed polygon coordinate rings [[lat, lon], ...]."""
    remaining = [list(w) for w in way_coord_lists if len(w) >= 2]
    rings: List[List[List[float]]] = []
    while remaining:
        current = remaining.pop(0)
        changed = True
        while changed and len(current) >= 2 and current[0] != current[-1]:
            changed = False
            start_pt = current[0]
            end_pt = current[-1]
            for idx, seg in enumerate(remaining):
                if seg[0] == end_pt:
                    current.extend(seg[1:])
                    remaining.pop(idx)
                    changed = True
                    break
                if seg[-1] == end_pt:
                    current.extend(reversed(seg[:-1]))
                    remaining.pop(idx)
                    changed = True
                    break
                if seg[-1] == start_pt:
                    current = seg[:-1] + current
                    remaining.pop(idx)
                    changed = True
                    break
                if seg[0] == start_pt:
                    current = list(reversed(seg[1:])) + current
                    remaining.pop(idx)
                    changed = True
                    break
        if len(current) >= 3:
            # Decimate ultra-dense polygon vertices (> 15 m apart ~ 0.00015 deg) to keep DB fast & compact
            simplified: List[List[float]] = []
            last_la, last_lo = -999.0, -999.0
            for la, lo in current:
                if abs(la - last_la) > 0.00015 or abs(lo - last_lo) > 0.00015:
                    simplified.append([round(la, 5), round(lo, 5)])
                    last_la, last_lo = la, lo
            if len(simplified) >= 3:
                rings.append(simplified)
    return rings


def init_db(db_path: Path) -> sqlite3.Connection:
    if db_path.exists():
        db_path.unlink()
    db_path.parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(str(db_path))
    conn.execute("PRAGMA journal_mode = OFF")
    conn.execute("PRAGMA synchronous = OFF")
    conn.execute(
        """
        CREATE TABLE roads (
            id INTEGER PRIMARY KEY,
            highway TEXT,
            ref TEXT,
            name TEXT,
            lanes INTEGER,
            is_divided INTEGER,
            maxspeed INTEGER,
            min_lat REAL,
            max_lat REAL,
            min_lon REAL,
            max_lon REAL,
            coords_json TEXT
        )
        """
    )
    conn.execute(
        """
        CREATE TABLE municipalities (
            id INTEGER PRIMARY KEY,
            name TEXT,
            admin_level INTEGER,
            min_lat REAL,
            max_lat REAL,
            min_lon REAL,
            max_lon REAL,
            polygon_json TEXT
        )
        """
    )
    conn.execute(
        """
        CREATE TABLE schools (
            id INTEGER PRIMARY KEY,
            name TEXT,
            lat REAL,
            lon REAL
        )
        """
    )
    return conn


def finalize_db(conn: sqlite3.Connection) -> None:
    conn.execute("CREATE INDEX idx_roads_bbox ON roads(min_lat, max_lat, min_lon, max_lon)")
    conn.execute(
        "CREATE INDEX idx_muni_bbox ON municipalities(min_lat, max_lat, min_lon, max_lon)"
    )
    conn.execute("CREATE INDEX idx_schools_lat_lon ON schools(lat, lon)")
    conn.commit()
    conn.execute("VACUUM")
    conn.close()


# ---------------------------------------------------------------------------
# Pure Python stdlib OSM PBF parser
# ---------------------------------------------------------------------------

def _read_varint(buf: memoryview, pos: int) -> Tuple[int, int]:
    result = 0
    shift = 0
    while True:
        b = buf[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if not (b & 0x80):
            return result, pos
        shift += 7


def _zigzag(v: int) -> int:
    return (v >> 1) ^ -(v & 1)


def _iter_fields(buf: memoryview) -> Iterable[Tuple[int, int, object]]:
    pos = 0
    n = len(buf)
    while pos < n:
        tag, pos = _read_varint(buf, pos)
        field_num = tag >> 3
        wire_type = tag & 0x07
        if wire_type == 0:
            val, pos = _read_varint(buf, pos)
            yield field_num, wire_type, val
        elif wire_type == 2:
            length, pos = _read_varint(buf, pos)
            yield field_num, wire_type, buf[pos : pos + length]
            pos += length
        elif wire_type == 1:
            pos += 8
        elif wire_type == 5:
            pos += 4
        else:
            raise ValueError(f"Unsupported protobuf wire type {wire_type}")


def _read_packed_varints(buf: memoryview, signed: bool = False) -> List[int]:
    out: List[int] = []
    pos = 0
    n = len(buf)
    while pos < n:
        v, pos = _read_varint(buf, pos)
        out.append(_zigzag(v) if signed else v)
    return out


def _iter_pbf_blobs(pbf_path: Path) -> Iterable[Tuple[str, bytes]]:
    with pbf_path.open("rb") as f:
        while True:
            hdr_len_bytes = f.read(4)
            if not hdr_len_bytes:
                break
            hdr_len = struct.unpack(">I", hdr_len_bytes)[0]
            hdr_raw = memoryview(f.read(hdr_len))
            blob_type = ""
            datasize = 0
            for fnum, wtype, val in _iter_fields(hdr_raw):
                if fnum == 1 and wtype == 2:
                    blob_type = bytes(val).decode("utf-8")
                elif fnum == 3 and wtype == 0:
                    datasize = int(val)
            blob_raw = memoryview(f.read(datasize))
            if blob_type != "OSMData":
                continue
            raw_data: Optional[bytes] = None
            zlib_data: Optional[bytes] = None
            for fnum, wtype, val in _iter_fields(blob_raw):
                if fnum == 1 and wtype == 2:
                    raw_data = bytes(val)
                elif fnum == 3 and wtype == 2:
                    zlib_data = bytes(val)
            if raw_data is not None:
                yield blob_type, raw_data
            elif zlib_data is not None:
                yield blob_type, zlib.decompress(zlib_data)


def _decode_string_table(buf: memoryview) -> List[str]:
    strings: List[str] = []
    for fnum, wtype, val in _iter_fields(buf):
        if fnum == 1 and wtype == 2:
            strings.append(bytes(val).decode("utf-8", errors="replace"))
    return strings


def _decode_primitive_block_header(buf: memoryview) -> Tuple[List[str], List[memoryview], int, int, int]:
    strings: List[str] = []
    groups: List[memoryview] = []
    granularity = 100
    lat_offset = 0
    lon_offset = 0
    for fnum, wtype, val in _iter_fields(buf):
        if fnum == 1 and wtype == 2:
            strings = _decode_string_table(val)
        elif fnum == 2 and wtype == 2:
            groups.append(val)
        elif fnum == 17 and wtype == 0:
            granularity = int(val)
        elif fnum == 18 and wtype == 0:
            lat_offset = int(val)
        elif fnum == 19 and wtype == 0:
            lon_offset = int(val)
    return strings, groups, granularity, lat_offset, lon_offset


def build_from_pbf(pbf_path: Path, db_path: Path) -> None:
    t0 = time.time()
    print(f"[PBF] Pass 1: scanning classified ways & Kerala boundaries in {pbf_path.name}...")

    classified_ways: List[Tuple[int, Dict[str, str], List[int]]] = []
    # Store all way node lists so relations can resolve their outer ways later
    needed_relation_way_ids: Set[int] = set()
    muni_relations: List[Tuple[int, str, int, List[int]]] = []
    kerala_state_way_ids: List[int] = []

    # First locate Kerala state relation & municipal relations + classified roads
    all_way_nodes_by_id: Dict[int, List[int]] = {}
    needed_node_ids: Set[int] = set()

    for _, raw_block in _iter_pbf_blobs(pbf_path):
        mv = memoryview(raw_block)
        strings, groups, _, _, _ = _decode_primitive_block_header(mv)
        for grp in groups:
            for gfnum, gwtype, gval in _iter_fields(grp):
                if gfnum == 3 and gwtype == 2:  # Way
                    wid = 0
                    keys: List[int] = []
                    vals: List[int] = []
                    refs: List[int] = []
                    for wfnum, wwtype, wval in _iter_fields(gval):
                        if wfnum == 1 and wwtype == 0:
                            wid = int(wval)
                        elif wfnum == 2 and wwtype == 2:
                            keys = _read_packed_varints(wval)
                        elif wfnum == 3 and wwtype == 2:
                            vals = _read_packed_varints(wval)
                        elif wfnum == 8 and wwtype == 2:
                            refs = _read_packed_varints(wval, signed=True)
                    tags = {strings[k]: strings[v] for k, v in zip(keys, vals)}
                    hw = tags.get("highway", "").lower()
                    node_list: List[int] = []
                    acc = 0
                    for d in refs:
                        acc += d
                        node_list.append(acc)
                    if hw in CLASSIFIED_HIGHWAYS and len(node_list) >= 2:
                        classified_ways.append((wid, tags, node_list))
                        needed_node_ids.update(node_list)
                    # Keep boundary/outer ways indexed lightly? No, all ways would take too much RAM (~10M ways);
                    # Instead wait: relations sit AFTER ways in PBF, so let's collect relations first or keep compact!
                elif gfnum == 4 and gwtype == 2:  # Relation
                    rid = 0
                    keys = []
                    vals = []
                    roles: List[int] = []
                    memids: List[int] = []
                    types: List[int] = []
                    for rfnum, rwtype, rval in _iter_fields(gval):
                        if rfnum == 1 and rwtype == 0:
                            rid = int(rval)
                        elif rfnum == 2 and rwtype == 2:
                            keys = _read_packed_varints(rval)
                        elif rfnum == 3 and rwtype == 2:
                            vals = _read_packed_varints(rval)
                        elif rfnum == 8 and rwtype == 2:
                            roles = _read_packed_varints(rval)
                        elif rfnum == 9 and rwtype == 2:
                            memids = _read_packed_varints(rval, signed=True)
                        elif rfnum == 10 and rwtype == 2:
                            types = _read_packed_varints(rval)
                    tags = {strings[k]: strings[v] for k, v in zip(keys, vals)}
                    if tags.get("boundary") in {"administrative", "local_authority"}:
                        members: List[Tuple[int, str, int]] = []
                        m_acc = 0
                        for r_sid, dm, mtype in zip(roles, memids, types):
                            m_acc += dm
                            if mtype == 1:  # WAY
                                role = strings[r_sid]
                                if role in ("outer", ""):
                                    members.append((m_acc, role, mtype))
                        lvl = tags.get("admin_level")
                        iso = tags.get("ISO3166-2", "")
                        nm = (tags.get("name:en") or tags.get("name") or "")
                        if lvl == "4" and (iso == "IN-KL" or nm.lower() == "kerala"):
                            kerala_state_way_ids.extend(m[0] for m in members)
                            needed_relation_way_ids.update(m[0] for m in members)
                        else:
                            is_muni, clean_name, lvl_int = is_kerala_municipality_relation(tags)
                            if is_muni and clean_name and members:
                                way_ids = [m[0] for m in members]
                                muni_relations.append((rid, clean_name, lvl_int, way_ids))
                                needed_relation_way_ids.update(way_ids)

    print(
        f"[PBF] Found {len(classified_ways)} classified ways across South India, "
        f"{len(muni_relations)} candidate municipalities, {len(kerala_state_way_ids)} state boundary ways "
        f"({time.time()-t0:.1f}s)"
    )

    # Pass 1b: collect node lists for relation outer ways
    if needed_relation_way_ids:
        for _, raw_block in _iter_pbf_blobs(pbf_path):
            mv = memoryview(raw_block)
            # Quick check: skip DenseNodes-only blocks quickly by checking field 2 group subfields
            strings, groups, _, _, _ = _decode_primitive_block_header(mv)
            for grp in groups:
                for gfnum, gwtype, gval in _iter_fields(grp):
                    if gfnum == 3 and gwtype == 2:
                        wid = 0
                        refs = []
                        for wfnum, wwtype, wval in _iter_fields(gval):
                            if wfnum == 1 and wwtype == 0:
                                wid = int(wval)
                            elif wfnum == 8 and wwtype == 2:
                                refs = _read_packed_varints(wval, signed=True)
                        if wid in needed_relation_way_ids:
                            node_list = []
                            acc = 0
                            for d in refs:
                                acc += d
                                node_list.append(acc)
                            all_way_nodes_by_id[wid] = node_list
                            needed_node_ids.update(node_list)

    print(f"[PBF] Pass 2: resolving {len(needed_node_ids)} node coordinates inside Kerala envelope...")
    node_coords: Dict[int, Tuple[float, float]] = {}
    for _, raw_block in _iter_pbf_blobs(pbf_path):
        mv = memoryview(raw_block)
        _, groups, granularity, lat_off, lon_off = _decode_primitive_block_header(mv)
        for grp in groups:
            for gfnum, gwtype, gval in _iter_fields(grp):
                if gfnum == 1 and gwtype == 2:  # Node
                    nid = 0
                    la = 0
                    lo = 0
                    for nfnum, nwtype, nval in _iter_fields(gval):
                        if nfnum == 1 and nwtype == 0:
                            nid = int(nval)
                        elif nfnum == 8 and nwtype == 0:
                            la = _zigzag(int(nval))
                        elif nfnum == 9 and nwtype == 0:
                            lo = _zigzag(int(nval))
                    if nid in needed_node_ids:
                        lat_deg = 1e-9 * (lat_off + granularity * la)
                        lon_deg = 1e-9 * (lon_off + granularity * lo)
                        if KL_MIN_LAT <= lat_deg <= KL_MAX_LAT and KL_MIN_LON <= lon_deg <= KL_MAX_LON:
                            node_coords[nid] = (lat_deg, lon_deg)
                elif gfnum == 2 and gwtype == 2:  # DenseNodes
                    ids: List[int] = []
                    lats: List[int] = []
                    lons: List[int] = []
                    for dfnum, dwtype, dval in _iter_fields(gval):
                        if dfnum == 1 and dwtype == 2:
                            ids = _read_packed_varints(dval, signed=True)
                        elif dfnum == 8 and dwtype == 2:
                            lats = _read_packed_varints(dval, signed=True)
                        elif dfnum == 9 and dwtype == 2:
                            lons = _read_packed_varints(dval, signed=True)
                    nid_acc = 0
                    la_acc = 0
                    lo_acc = 0
                    for di, dla, dlo in zip(ids, lats, lons):
                        nid_acc += di
                        la_acc += dla
                        lo_acc += dlo
                        if nid_acc in needed_node_ids:
                            lat_deg = 1e-9 * (lat_off + granularity * la_acc)
                            lon_deg = 1e-9 * (lon_off + granularity * lo_acc)
                            if KL_MIN_LAT <= lat_deg <= KL_MAX_LAT and KL_MIN_LON <= lon_deg <= KL_MAX_LON:
                                node_coords[nid_acc] = (lat_deg, lon_deg)

    # Assemble Kerala state polygon for exact point-in-Kerala filtering
    kerala_state_polys: List[Tuple[Tuple[float, float, float, float], List[List[float]]]] = []
    if kerala_state_way_ids:
        way_pts = []
        for wid in kerala_state_way_ids:
            nids = all_way_nodes_by_id.get(wid, [])
            pts = [node_coords[n] for n in nids if n in node_coords]
            if len(pts) >= 2:
                way_pts.append(pts)
        for ring in stitch_way_rings(way_pts):
            lats = [p[0] for p in ring]
            lons = [p[1] for p in ring]
            kerala_state_polys.append(((min(lats), max(lats), min(lons), max(lons)), ring))

    print(
        f"[PBF] Resolved {len(node_coords)} Kerala nodes; "
        f"state polygons={len(kerala_state_polys)} ({time.time()-t0:.1f}s)"
    )

    conn = init_db(db_path)
    road_rows = []
    for wid, tags, nids in classified_ways:
        pts = [node_coords[n] for n in nids if n in node_coords]
        if len(pts) < 2:
            continue
        mid_lat, mid_lon = pts[len(pts) // 2]
        if kerala_state_polys and not point_in_polygons(mid_lat, mid_lon, kerala_state_polys):
            continue
        lats = [p[0] for p in pts]
        lons = [p[1] for p in pts]
        lanes, is_divided = parse_lanes_and_divided(tags)
        maxspeed = parse_maxspeed(tags)
        ref = parse_highway_refs(tags.get("ref"))
        name = (tags.get("name") or "").strip() or None
        coords_json = json.dumps([[round(la, 6), round(lo, 6)] for la, lo in pts], separators=(",", ":"))
        road_rows.append(
            (
                wid,
                tags["highway"].lower(),
                ref,
                name,
                lanes,
                is_divided,
                maxspeed,
                min(lats),
                max(lats),
                min(lons),
                max(lons),
                coords_json,
            )
        )

    conn.executemany(
        """
        INSERT OR REPLACE INTO roads
        (id, highway, ref, name, lanes, is_divided, maxspeed, min_lat, max_lat, min_lon, max_lon, coords_json)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        road_rows,
    )

    muni_rows = []
    for rid, clean_name, lvl_int, way_ids in muni_relations:
        way_pts = []
        for wid in way_ids:
            nids = all_way_nodes_by_id.get(wid, [])
            pts = [node_coords[n] for n in nids if n in node_coords]
            if len(pts) >= 2:
                way_pts.append(pts)
        rings = stitch_way_rings(way_pts)
        if not rings:
            continue
        largest_ring = max(rings, key=len)
        sample_pt = largest_ring[len(largest_ring) // 2]
        if kerala_state_polys and not point_in_polygons(sample_pt[0], sample_pt[1], kerala_state_polys):
            continue
        lats = [p[0] for r in rings for p in r]
        lons = [p[1] for r in rings for p in r]
        poly_json = json.dumps(largest_ring if len(rings) == 1 else rings, separators=(",", ":"))
        muni_rows.append(
            (
                rid,
                clean_name,
                lvl_int,
                min(lats),
                max(lats),
                min(lons),
                max(lons),
                poly_json,
            )
        )

    conn.executemany(
        """
        INSERT OR REPLACE INTO municipalities
        (id, name, admin_level, min_lat, max_lat, min_lon, max_lon, polygon_json)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        """,
        muni_rows,
    )

    school_rows = list(fetch_kerala_schools_overpass().values())
    conn.executemany(
        """
        INSERT OR REPLACE INTO schools
        (id, name, lat, lon)
        VALUES (?, ?, ?, ?)
        """,
        school_rows,
    )

    finalize_db(conn)
    print(
        f"[PBF] Built {db_path} ({db_path.stat().st_size / 1e6:.2f} MB) with "
        f"{len(road_rows)} Kerala classified roads, {len(muni_rows)} municipalities & {len(school_rows)} schools in {time.time()-t0:.1f}s."
    )


# ---------------------------------------------------------------------------
# Overpass tiled downloader (primary online source when Overpass is healthy)
# ---------------------------------------------------------------------------

def _post_overpass(query: str) -> Optional[dict]:
    data = urllib.parse.urlencode({"data": query}).encode("utf-8")
    for endpoint in OVERPASS_ENDPOINTS:
        for attempt in range(2):
            try:
                req = urllib.request.Request(
                    endpoint,
                    data=data,
                    headers={"User-Agent": "Velora-DB-Builder/2.0"},
                )
                with urllib.request.urlopen(req, timeout=45) as resp:
                    body = resp.read().decode("utf-8")
                    if body.lstrip().startswith("{"):
                        return json.loads(body)
            except Exception as ex:
                print(f"[Overpass] {endpoint} attempt {attempt+1} failed: {ex}", file=sys.stderr)
                time.sleep(1.5)
    return None


def _school_element_uid(el_type: str, raw_id: int) -> int:
    if el_type == "way":
        return 1_000_000_000_000 + raw_id
    if el_type == "relation":
        return 2_000_000_000_000 + raw_id
    return raw_id


def fetch_kerala_schools_overpass() -> Dict[int, tuple]:
    schools_by_id: Dict[int, tuple] = {}
    for label, s_lat, w_lon, n_lat, e_lon in KERALA_TILES:
        print(f"[Overpass] Fetching schools in tile {label} ({s_lat},{w_lon},{n_lat},{e_lon})...")
        q = f"""
        [out:json][timeout:35];
        nwr({s_lat},{w_lon},{n_lat},{e_lon})["amenity"="school"];
        out center tags;
        """.strip()
        payload = _post_overpass(q)
        if not payload:
            print(f"[Overpass] Warning: schools tile {label} failed, skipping.", file=sys.stderr)
            continue
        for el in payload.get("elements", []):
            el_type = el.get("type")
            raw_id = el.get("id")
            if raw_id is None or el_type not in {"node", "way", "relation"}:
                continue
            lat = el.get("lat")
            lon = el.get("lon")
            if lat is None or lon is None:
                center = el.get("center") or {}
                lat = center.get("lat")
                lon = center.get("lon")
            if lat is None or lon is None:
                continue
            if not (KL_MIN_LAT <= lat <= KL_MAX_LAT and KL_MIN_LON <= lon <= KL_MAX_LON):
                continue
            tags = el.get("tags") or {}
            name = (tags.get("name:en") or tags.get("name") or "").strip() or "School Zone"
            uid = _school_element_uid(el_type, int(raw_id))
            schools_by_id[uid] = (uid, name, round(float(lat), 6), round(float(lon), 6))
    return schools_by_id


def build_from_overpass(db_path: Path) -> bool:
    roads_by_id: Dict[int, tuple] = {}
    munis_by_id: Dict[int, tuple] = {}
    schools_by_id: Dict[int, tuple] = {}

    for label, s_lat, w_lon, n_lat, e_lon in KERALA_TILES:
        print(f"[Overpass] Fetching tile {label} ({s_lat},{w_lon},{n_lat},{e_lon})...")
        q = f"""
        [out:json][timeout:45];
        (
          way({s_lat},{w_lon},{n_lat},{e_lon})["highway"~"^(motorway|trunk|primary|secondary|tertiary)$"];
        );
        out tags geom;
        """.strip()
        payload = _post_overpass(q)
        if not payload:
            return False
        for el in payload.get("elements", []):
            if el.get("type") != "way":
                continue
            tags = el.get("tags") or {}
            hw = tags.get("highway", "").lower()
            if hw not in CLASSIFIED_HIGHWAYS:
                continue
            geom = el.get("geometry") or []
            if len(geom) < 2:
                continue
            pts = [(pt["lat"], pt["lon"]) for pt in geom if "lat" in pt and "lon" in pt]
            if len(pts) < 2:
                continue
            lats = [p[0] for p in pts]
            lons = [p[1] for p in pts]
            lanes, is_divided = parse_lanes_and_divided(tags)
            maxspeed = parse_maxspeed(tags)
            ref = parse_highway_refs(tags.get("ref"))
            name = (tags.get("name") or "").strip() or None
            coords_json = json.dumps([[round(la, 6), round(lo, 6)] for la, lo in pts], separators=(",", ":"))
            roads_by_id[el["id"]] = (
                el["id"],
                hw,
                ref,
                name,
                lanes,
                is_divided,
                maxspeed,
                min(lats),
                max(lats),
                min(lons),
                max(lons),
                coords_json,
            )

    print("[Overpass] Fetching Kerala municipal boundaries...")
    for label, s_lat, w_lon, n_lat, e_lon in KERALA_MUNI_BANDS:
        muni_q = f"""
        [out:json][timeout:35];
        rel({s_lat},{w_lon},{n_lat},{e_lon})["boundary"~"^(administrative|local_authority)$"]["admin_level"="8"];
        out geom;
        """.strip()
        muni_payload = _post_overpass(muni_q)
        if not muni_payload:
            continue
        for el in muni_payload.get("elements", []):
            if el.get("type") != "relation":
                continue
            tags = el.get("tags") or {}
            is_muni, clean_name, lvl_int = is_kerala_municipality_relation(tags)
            if not is_muni or not clean_name:
                continue
            way_pts = []
            for m in el.get("members", []):
                if m.get("type") == "way" and m.get("role", "") in ("outer", ""):
                    pts = [(pt["lat"], pt["lon"]) for pt in m.get("geometry", []) if "lat" in pt and "lon" in pt]
                    if len(pts) >= 2:
                        way_pts.append(pts)
            rings = stitch_way_rings(way_pts)
            if not rings:
                continue
            largest = max(rings, key=len)
            lats = [p[0] for r in rings for p in r]
            lons = [p[1] for r in rings for p in r]
            poly_json = json.dumps(largest if len(rings) == 1 else rings, separators=(",", ":"))
            munis_by_id[el["id"]] = (
                el["id"],
                clean_name,
                lvl_int,
                min(lats),
                max(lats),
                min(lons),
                max(lons),
                poly_json,
            )

    if not roads_by_id:
        return False

    schools_by_id = fetch_kerala_schools_overpass()

    conn = init_db(db_path)
    conn.executemany(
        """
        INSERT OR REPLACE INTO roads
        (id, highway, ref, name, lanes, is_divided, maxspeed, min_lat, max_lat, min_lon, max_lon, coords_json)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        list(roads_by_id.values()),
    )
    conn.executemany(
        """
        INSERT OR REPLACE INTO municipalities
        (id, name, admin_level, min_lat, max_lat, min_lon, max_lon, polygon_json)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        """,
        list(munis_by_id.values()),
    )
    conn.executemany(
        """
        INSERT OR REPLACE INTO schools
        (id, name, lat, lon)
        VALUES (?, ?, ?, ?)
        """,
        list(schools_by_id.values()),
    )
    finalize_db(conn)
    print(
        f"[Overpass] Built {db_path} ({db_path.stat().st_size / 1e6:.2f} MB) with "
        f"{len(roads_by_id)} roads, {len(munis_by_id)} municipalities & {len(schools_by_id)} schools."
    )
    return True


def verify_db_sample(db_path: Path) -> None:
    conn = sqlite3.connect(str(db_path))
    cur = conn.cursor()
    road_count = cur.execute("SELECT COUNT(*) FROM roads").fetchone()[0]
    muni_count = cur.execute("SELECT COUNT(*) FROM municipalities").fetchone()[0]
    school_count = cur.execute("SELECT COUNT(*) FROM schools").fetchone()[0]
    nh66 = cur.execute("SELECT COUNT(*) FROM roads WHERE ref LIKE 'NH 66%'").fetchone()[0]
    nh544 = cur.execute("SELECT COUNT(*) FROM roads WHERE ref LIKE 'NH 544%'").fetchone()[0]
    sh1 = cur.execute("SELECT COUNT(*) FROM roads WHERE ref LIKE 'SH 1%'").fetchone()[0]
    print(f"[Verify] roads={road_count}, municipalities={muni_count}, schools={school_count}, NH66={nh66}, NH544={nh544}, SH1={sh1}")

    def test_point(label: str, lat: float, lon: float) -> None:
        t_start = time.perf_counter()
        rows = cur.execute(
            """
            SELECT id, highway, ref, name, lanes, is_divided, maxspeed, coords_json
            FROM roads
            WHERE min_lat <= ? AND max_lat >= ? AND min_lon <= ? AND max_lon >= ?
            """,
            (lat + 0.0006, lat - 0.0006, lon + 0.0006, lon - 0.0006),
        ).fetchall()
        dt_ms = (time.perf_counter() - t_start) * 1000.0
        muni_rows = cur.execute(
            """
            SELECT name, admin_level, polygon_json
            FROM municipalities
            WHERE min_lat <= ? AND max_lat >= ? AND min_lon <= ? AND max_lon >= ?
            """,
            (lat, lat, lon, lon),
        ).fetchall()
        print(f"  {label} ({lat}, {lon}) -> candidate_roads={len(rows)} in {dt_ms:.2f} ms, bbox_munis={len(muni_rows)}")
        for r in rows[:4]:
            print(f"     id={r[0]} hw={r[1]} ref={r[2]} name={r[3]} lanes={r[4]} div={r[5]} max={r[6]}")

    test_point("Kochi NH66", 10.0261, 76.3083)
    test_point("MC Road SH1", 9.9816, 76.5780)
    conn.close()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--out",
        default=str(Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets" / "kerala_roads.db"),
    )
    parser.add_argument("--pbf", default="", help="Path to local southern-zone-latest.osm.pbf")
    parser.add_argument("--source", choices=["auto", "overpass", "pbf"], default="auto")
    parser.add_argument(
        "--schools-only",
        action="store_true",
        help="Populate/refresh the schools table from Overpass inside an existing kerala_roads.db",
    )
    args = parser.parse_args()

    out_path = Path(args.out).resolve()

    if args.schools_only:
        if not out_path.exists():
            print(f"[Error] {out_path} does not exist yet.", file=sys.stderr)
            sys.exit(1)
        schools_by_id = fetch_kerala_schools_overpass()
        if not schools_by_id:
            print("[Error] No schools fetched from Overpass.", file=sys.stderr)
            sys.exit(1)
        conn = sqlite3.connect(str(out_path))
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS schools (
                id INTEGER PRIMARY KEY,
                name TEXT,
                lat REAL,
                lon REAL
            )
            """
        )
        conn.execute("DELETE FROM schools")
        conn.executemany(
            """
            INSERT OR REPLACE INTO schools (id, name, lat, lon)
            VALUES (?, ?, ?, ?)
            """,
            list(schools_by_id.values()),
        )
        conn.execute("CREATE INDEX IF NOT EXISTS idx_schools_lat_lon ON schools(lat, lon)")
        conn.commit()
        conn.execute("VACUUM")
        conn.close()
        verify_db_sample(out_path)
        return

    if args.source in ("auto", "overpass") and not args.pbf:
        ok = build_from_overpass(out_path)
        if ok:
            verify_db_sample(out_path)
            return
        if args.source == "overpass":
            sys.exit(1)
        print("[Auto] Overpass unavailable/timed out — falling back to Geofabrik PBF...")

    pbf_path = Path(args.pbf) if args.pbf else Path(os.path.join(os.path.expanduser("~"), ".cache", "velora", "southern-zone-latest.osm.pbf"))
    if not pbf_path.exists():
        pbf_path.parent.mkdir(parents=True, exist_ok=True)
        print(f"[Download] Downloading {GEOFABRIK_SOUTH_INDIA_PBF} to {pbf_path}...")
        req = urllib.request.Request(GEOFABRIK_SOUTH_INDIA_PBF, headers={"User-Agent": "Velora-DB-Builder/2.0"})
        with urllib.request.urlopen(req, timeout=300) as r, pbf_path.open("wb") as f:
            while True:
                chunk = r.read(1024 * 1024)
                if not chunk:
                    break
                f.write(chunk)

    build_from_pbf(pbf_path, out_path)
    verify_db_sample(out_path)


if __name__ == "__main__":
    main()
