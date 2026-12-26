"""The home intent, settings and current dock have separate responsibilities."""
from pathlib import Path
from hashlib import sha256
import os
try:
    from .integrate import method, replace
except ImportError:
    from integrate import method, replace

ACTIVITY='com/baidu/carlifevehicle/CarlifeActivity'
BASE={
'ac1':'e0f0aa75de2db1cc0121dba2d66c300276bbf8ee1fd400274685b7803a5d99de',
'g32':'5ed58fa03917c1702d737076773a2858dc71b6eb6556452b6e8965c98d7fae48',
'l42':'4d63301ae1ae3c5ea06036e1489e601ebb5393d1340ceda0339c84c1670e4292',
'z32':'baee0b7dd408d5ba428d75455630192292fd89da7c1b72230fc5e1b5d57d1825',
ACTIVITY:'c332c6cb84340f817b6b531820bf4795c9474f1746c64c9513fc36ae6bbce263',
}
ENTER='Lac1;->enter141(Lcom/baidu/carlifevehicle/CarlifeActivity;Landroid/content/Intent;Z)V'

def activity(s):
    # Only after the activity and its page manager are registered. Avoid rearming
    # on saved-state recreation. The incoming MAIN is checked in Java.
    marker='    sput-object p0, Lcom/baidu/carlifevehicle/CarlifeActivity;->P1:Lcom/baidu/carlifevehicle/CarlifeActivity;'
    s=method(s,' onCreate(Landroid/os/Bundle;)V',lambda b:replace(b,marker,marker+'''
    if-nez p1, :restored141
    invoke-virtual {p0}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;
    move-result-object v1
    const/4 v2, 0x0
    invoke-static {p0, v1, v2}, '''+ENTER+'''
    :restored141'''))
    marker='    invoke-virtual {p0, p1, v0}, Lcom/baidu/carlifevehicle/CarlifeActivity;->A(Landroid/content/Intent;Z)V'
    return method(s,' onNewIntent(Landroid/content/Intent;)V',lambda b:replace(b,marker,
        marker+'\n    const/4 v0, 0x1\n    invoke-static {p0, p1, v0}, '+ENTER))

def page(s):
    marker='    invoke-virtual {p0, p1, v2}, Lac1;->J(IZ)V'
    s=method(s,' p(Landroid/view/LayoutInflater;',lambda b:replace(b,marker,'''    invoke-static {p1}, Lcom/carmore/p1/Home141;->initial(I)I
    move-result p1
'''+marker+'''
    invoke-direct {p0}, Lac1;->ready141()V'''))
    return s+'''
.method private final ready141()V
    .locals 2
    iget-object v0, p0, Llg;->o1:Landroid/view/View;
    invoke-static {}, Lac1;->K()I
    move-result v1
    invoke-static {v0, v1}, Lcom/carmore/p1/Home141;->ready(Landroid/view/View;I)Z
    move-result v0
    if-eqz v0, :done
    invoke-static {}, LCarMoreAndroidHotspot;->default141()V
    :done
    return-void
.end method

.method public static enter141(Lcom/baidu/carlifevehicle/CarlifeActivity;Landroid/content/Intent;Z)V
    .locals 3
    invoke-static {}, Lac1;->K()I
    move-result v0
    invoke-static {p0, p1, v0}, Lcom/carmore/p1/Home141;->begin(Landroid/app/Activity;Landroid/content/Intent;I)I
    move-result v0
    if-ltz v0, :done
    const/4 v1, 0x1
    if-gt v0, v1, :selected
    invoke-static {v0}, Lac1;->O(I)V
    :selected
    if-eqz p2, :done
    iget-object v0, p0, Lcom/baidu/carlifevehicle/CarlifeActivity;->B1:Lr5;
    if-eqz v0, :done
    iget-object v0, v0, Lr5;->X:Ljava/lang/Object;
    instance-of v2, v0, Lac1;
    if-nez v2, :paint
    invoke-virtual {p0}, Lcom/baidu/carlifevehicle/CarlifeActivity;->w()V
    iget-object v0, p0, Lcom/baidu/carlifevehicle/CarlifeActivity;->B1:Lr5;
    if-eqz v0, :done
    iget-object v0, v0, Lr5;->X:Ljava/lang/Object;
    instance-of v2, v0, Lac1;
    if-eqz v2, :done
    :paint
    check-cast v0, Lac1;
    iget-object v2, v0, Llg;->o1:Landroid/view/View;
    if-eqz v2, :done
    invoke-static {}, Lac1;->K()I
    move-result v2
    invoke-virtual {v0, v2, v1}, Lac1;->J(IZ)V
    invoke-direct {v0}, Lac1;->ready141()V
    :done
    return-void
.end method
'''

def use_home(s, call):
    return replace(s,'Lcom/carmore/p1/Manual;->'+call,'Lcom/carmore/p1/Home141;->'+call)

def setting(s):
    s=use_home(s,'select(I)Z')
    marker='    invoke-virtual {p1, v0, v2}, Lac1;->J(IZ)V'
    return method(s,' b(I)V',lambda b:replace(b,marker,'''    const/4 v2, 0x1
    if-ne v0, v2, :mode141
    invoke-static {v0}, LCarMoreProjectionRecovery;->cmChooseTransport(I)V
    :mode141
    const/4 v2, 0x0
'''+marker+'''
    const/4 v2, 0x1
    if-ne v0, v2, :cond_31
    invoke-static {}, LCarMoreAndroidHotspot;->default141()V'''))

def apply(root):
    for name,fn in {'ac1':page,'g32':setting,'l42':lambda s:use_home(s,'summary('),
                    'z32':lambda s:use_home(s,'options('),ACTIVITY:activity}.items():
        path=Path(root)/(name+'.smali')
        data = path.read_bytes()
        if os.name == 'nt':
            data = data.replace(b'\r\n', b'\n')
        assert sha256(data).hexdigest()==BASE[name],name
        path.write_text(fn(path.read_text()))
    return set(BASE)
