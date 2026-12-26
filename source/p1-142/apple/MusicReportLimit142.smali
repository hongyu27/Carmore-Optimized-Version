# Only reached after the first five pause or recovery reports. s6 is installed
# for direct music before worker startup, even on tracks too small for t6.
# The caller uses this value exclusively as a diagnostic counter ceiling.
.method private final musicReportLimit142()I
    .locals 2
    iget-object v0, p0, Lcom/shilapi/xcertplay/media/w;->s6:Lcom/carmore/shaded/h40;
    if-eqz v0, :stock
    iget-object v0, p0, Lcom/shilapi/xcertplay/media/w;->H5:Lcom/carmore/shaded/w7;
    invoke-virtual {v0}, Lcom/carmore/shaded/w7;->l()I
    move-result v0
    const/16 v1, 0x66
    if-ne v0, v1, :stock
    const/16 v0, 0x20
    return v0
    :stock
    const/4 v0, 0x5
    return v0
.end method
