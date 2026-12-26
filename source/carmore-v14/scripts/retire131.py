"""P1.6: retire only the pinned obsolete mode-2 click and first-run permission guide.
All base changes apply to a temporary copy. Keep wireless prompt art and USB migrations."""
from hashlib import sha256

def retire(text):
    for start,end,expected in (
        ('    if-ne p1, v1, :cond_201','    :cond_201\n','3bfce0198881ea873a846e51bf1a7620a23572327c6799af4339030cbf8a0bcc'),
        ('    const v0, 0x7f0a00e7','    :cond_81\n','f672561171989fe2a2d05981582f0cad1f08b059902438ddccd7955abb2559ad')):
        if text.count(start)!=1: raise ValueError('unexpected legacy direct entry point')
        i=text.index(start)
        j=text.index(end,i)
        if sha256(text[i:j].encode()).hexdigest()!=expected: raise ValueError('changed legacy block')
        text=text[:i]+text[j:]
    return text
