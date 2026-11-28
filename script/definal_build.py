#!/usr/bin/env python3
# De-finalize android.os.Build fields in a framework.jar (binary, no smali tools).
# Usage: python3 definal_build.py <framework.jar> <output.jar>
import sys, zipfile, struct, io

FIELDS={"BRAND","MANUFACTURER","DEVICE","PRODUCT","MODEL","FINGERPRINT"}
ACC_FINAL=0x10

def uleb(d,o):
    r=0;s=0
    while True:
        b=d[o];o+=1;r|=(b&0x7f)<<s
        if not(b&0x80):break
        s+=7
    return r,o
def enc_uleb(v):
    out=bytearray()
    while True:
        b=v&0x7f;v>>=7
        if v: out.append(b|0x80)
        else: out.append(b);break
    return bytes(out)

def patch_dex(d):
    d=bytearray(d)
    u4=lambda o: struct.unpack_from('<I',d,o)[0]
    # header offsets
    string_ids_off=u4(60); type_ids_off=u4(68); field_ids_off=u4(84)
    field_ids_size=u4(80); class_defs_size=u4(96); class_defs_off=u4(100)
    type_ids_size=u4(64)
    def get_string(idx):
        o=u4(string_ids_off+4*idx); _,o=uleb(d,o)
        e=o
        while d[e]!=0:e+=1
        return d[o:e].decode('utf-8','replace')
    def type_str(ti): return get_string(u4(type_ids_off+4*ti))
    # find android/os/Build type idx
    build_ti=None
    for ti in range(type_ids_size):
        if type_str(ti)=='Landroid/os/Build;':
            build_ti=ti;break
    if build_ti is None: return None
    # field_ids[i] = class_idx(u2) type_idx(u2) name_idx(u4)
    def field_name(fi):
        o=field_ids_off+8*fi
        return get_string(u4(o+4))
    changed=0
    # iterate class_defs, find Build, walk class_data static fields
    for i in range(class_defs_size):
        o=class_defs_off+32*i
        if u4(o)!=build_ti: continue
        cdo=u4(o+24)
        if cdo==0: break
        p=cdo
        sf,p=uleb(d,p); inf,p=uleb(d,p); dm,p=uleb(d,p); vm,p=uleb(d,p)
        fi=0
        for _ in range(sf):
            diff,p=uleb(d,p)
            acc_off=p
            acc,p2=uleb(d,p)
            fi+=diff
            nm=field_name(fi)
            if nm in FIELDS and (acc&ACC_FINAL):
                new=acc&~ACC_FINAL
                enc_old=enc_uleb(acc); enc_new=enc_uleb(new)
                if len(enc_old)==len(enc_new):
                    d[acc_off:acc_off+len(enc_new)]=enc_new
                    changed+=1
                else:
                    raise SystemExit("uleb size change for "+nm)
            p=p2
        break
    if changed==0: return None
    # recompute signature(sha1 over[32:]) + checksum(adler32 over[12:])
    import hashlib, zlib
    sig=hashlib.sha1(bytes(d[32:])).digest(); d[12:32]=sig
    cs=zlib.adler32(bytes(d[12:]))&0xffffffff; struct.pack_into('<I',d,8,cs)
    return bytes(d), changed

def main():
    inp,out=sys.argv[1],sys.argv[2]
    zin=zipfile.ZipFile(inp,'r'); buf=io.BytesIO()
    zout=zipfile.ZipFile(buf,'w'); total=0
    for it in zin.infolist():
        data=zin.read(it.filename)
        if it.filename.endswith('.dex'):
            r=patch_dex(data)
            if r: data,c=r; total+=c; print(f"  {it.filename}: de-finalized {c} field(s)")
        zi=zipfile.ZipInfo(it.filename, date_time=it.date_time)
        zi.compress_type=it.compress_type; zi.external_attr=it.external_attr
        zout.writestr(zi,data)
    zin.close(); zout.close()
    open(out,'wb').write(buf.getvalue())
    print(f"Done. Total fields de-finalized: {total} -> {out}")
    if total!=6: print(f"WARNING: expected 6, got {total}")

if __name__=="__main__": main()

