"""A minimal writer for the NBT format structure files use. Only what a structure template needs."""
import gzip
import struct

END, INT, STRING, LIST, COMPOUND = 0, 3, 8, 9, 10


class Int(int):
    """Marks a Python int as an NBT int; plain ints are rejected so nothing is written with the wrong width by accident."""


def _name(text):
    data = text.encode("utf-8")
    return struct.pack(">H", len(data)) + data


def _type_of(value):
    if isinstance(value, Int):
        return INT
    if isinstance(value, str):
        return STRING
    if isinstance(value, list):
        return LIST
    if isinstance(value, dict):
        return COMPOUND
    raise TypeError(f"cannot write {value!r} as NBT")


def _payload(value):
    kind = _type_of(value)
    if kind == INT:
        return struct.pack(">i", value)
    if kind == STRING:
        return _name(value)
    if kind == LIST:
        element = _type_of(value[0]) if value else END
        return struct.pack(">bi", element, len(value)) + b"".join(_payload(item) for item in value)
    return b"".join(struct.pack(">b", _type_of(item)) + _name(key) + _payload(item) for key, item in value.items()) + b"\x00"


def write(path, root):
    """Writes a compound as a gzipped NBT file with an unnamed root, as the game does."""
    data = struct.pack(">b", COMPOUND) + _name("") + _payload(root)
    with gzip.GzipFile(path, "wb", mtime=0) as handle:
        handle.write(data)
