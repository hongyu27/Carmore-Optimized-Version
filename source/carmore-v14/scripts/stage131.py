"""Label failures in the existing six-channel worker, after the 130 integration."""
from pathlib import Path
import re

_MANUAL = "Lcom/carmore/p1/Manual;->"
_LATCH = "Ljava/util/concurrent/CountDownLatch;"
_HOOK = (_MANUAL + "channelError(" + _LATCH
         + "Ljava/lang/String;Ljava/lang/Exception;Ljava/net/Socket;")


def _once(body, before, after):
    if body.count(before) != 1:
        raise ValueError("Expected exactly one s00.run anchor: " + before)
    return body.replace(before, after)


def instrument(text):
    """Use a method-local integer, never a shared last stage across workers."""
    start = text.index(".method public final run()V")
    stop = text.index(".end method", start)
    body = text[start:stop]
    if re.search(r"\bv9\b", body):
        raise ValueError("s00.run uses the old p0 alias")
    body = _once(body, ".registers 10\n", ".registers 11\n")
    # v9 is initialized before the first protected instruction. All pre-existing
    # inputs stay in their original locals. The worker already names this as p0.
    anchors = [
        (1, ":try_start_a\n"),
        (2, "invoke-virtual {v5, v6}, Ljava/net/Socket;->setTcpNoDelay(Z)V"),
        (3, "new-instance v6, Ljava/net/InetSocketAddress;"),
        (4, "invoke-static {v5, v6, v2}, " + _MANUAL + "bind("),
        (5, "invoke-virtual {v5, v6, v7}, Ljava/net/Socket;->connect("),
        (6, "new-instance v6, Ljava/lang/StringBuilder;"),
        (7, "invoke-virtual {v5}, Ljava/net/Socket;->toString()Ljava/lang/String;"),
        (8, "invoke-static {v0, v4}, Lta1;->a(Ljava/lang/String;Ljava/lang/String;)V"),
        (9, "new-instance v4, Lwk2;"),
        (10, "invoke-virtual {v1, v2, v4}, Lv00;->installProjectionSocket("),
        (11, "invoke-static {v8, v2, v4}, " + _MANUAL + "registered("),
        (12, "if-nez v4, :cond_"),
    ]
    cursor = 0
    for stage, anchor in anchors:
        needle = "    " + anchor
        position = body.index(needle, cursor)
        line = "    const/16 v9, 0x%x\n" % stage
        body = body[:position] + line + body[position:]
        cursor = position + len(line) + len(needle)
        if stage == 7:
            # The description call is distinct from formatting after it. Keep
            # invoke/move-result adjacent, including on the exceptional edge.
            result = "    move-result-object v4\n"
            cursor = body.index(result, cursor) + len(result)
            body = body[:cursor] + "    const/16 v9, 0x6\n" + body[cursor:]
    if cursor >= body.index("    .catch Ljava/lang/Exception;", body.index("->installProjectionSocket(")):
        raise ValueError("Stage marker outside the socket worker")
    body = _once(body, "invoke-static {v2, v3, v4, v5}, " + _HOOK + ")V",
                 "invoke-static {v2, v3, v4, v5, v9}, " + _HOOK + "I)V")
    return text[:start] + body + text[stop:]


def apply(base):
    worker = Path(base) / "s00.smali"
    original = worker.read_text(encoding="utf-8")
    worker.write_text(instrument(original), encoding="utf-8", newline="\n")
