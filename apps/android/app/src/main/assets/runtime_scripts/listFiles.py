import os
import sys
import json
def _safe_guest_path(raw,allowed_prefix=None):
    err_pseudo=('Accessing system pseudo-filesystem paths is not allowed' if os.environ.get('NOVACODE_LANG','zh').lower().startswith('en') else '不允许访问系统伪文件系统路径')
    err_loops=('Too many levels of symbolic links' if os.environ.get('NOVACODE_LANG','zh').lower().startswith('en') else '符号链接层级过深')
    norm_raw=os.path.normpath(os.path.abspath(raw))
    if allowed_prefix:
        prefix=os.path.normpath(os.path.abspath(allowed_prefix)).rstrip('/')
        if not prefix.startswith('/proc/1/root/') or len(prefix)<=len('/proc/1/root/') or os.path.islink(prefix):
            raise ValueError(err_pseudo)
        if norm_raw!=prefix and not norm_raw.startswith(prefix+'/'):
            raise ValueError(err_pseudo)
        rel=norm_raw[len(prefix):].lstrip('/')
        cur=prefix
        stack=[s for s in rel.split('/') if s and s!='.']
        hops=0
        while stack:
            seg=stack.pop(0)
            if seg=='..':
                if cur==prefix:raise ValueError(err_pseudo)
                cur=os.path.dirname(cur.rstrip('/'))
                if cur!=prefix and not cur.startswith(prefix+'/'):raise ValueError(err_pseudo)
                continue
            nxt=os.path.join(cur,seg)
            if os.path.islink(nxt):
                hops+=1
                if hops>40:raise ValueError(err_loops)
                target=os.readlink(nxt)
                joined=target if os.path.isabs(target) else os.path.join(cur,target)
                norm_t=os.path.normpath(joined)
                if norm_t!=prefix and not norm_t.startswith(prefix+'/'):raise ValueError(err_pseudo)
                cur=prefix
                rel_t=norm_t[len(prefix):].lstrip('/')
                stack=[s for s in rel_t.split('/') if s and s!='.']+stack
            else:
                cur=nxt
        if cur!=prefix and not cur.startswith(prefix+'/'):raise ValueError(err_pseudo)
        return cur
    cur='/'
    stack=[s for s in norm_raw.split('/') if s and s!='.']
    hops=0
    while stack:
        seg=stack.pop(0)
        if seg=='..':
            cur=os.path.dirname(cur.rstrip('/')) or '/'
            continue
        nxt=os.path.join(cur,seg)
        if nxt in ('/proc','/sys','/dev') or nxt.startswith(('/proc/','/sys/','/dev/')):
            raise ValueError(err_pseudo)
        if os.path.islink(nxt):
            hops+=1
            if hops>40:raise ValueError(err_loops)
            target=os.readlink(nxt)
            joined=target if os.path.isabs(target) else os.path.join(cur,target)
            norm_t=os.path.normpath(joined)
            if norm_t in ('/proc','/sys','/dev') or norm_t.startswith(('/proc/','/sys/','/dev/')):
                raise ValueError(err_pseudo)
            cur='/'
            stack=[s for s in norm_t.split('/') if s and s!='.']+stack
        else:
            cur=nxt
    real=os.path.realpath(cur)
    if real in ('/proc','/sys','/dev') or real.startswith(('/proc/','/sys/','/dev/')):
        raise ValueError(err_pseudo)
    return real
try:
    raw_abs=os.path.abspath(sys.argv[1])
    allowed=sys.argv[2] if len(sys.argv)>2 else None
    path=_safe_guest_path(raw_abs,allowed)
    entries=list(os.scandir(path))
    if len(entries)>5000:raise ValueError(('Directory has over 5,000 entries; enter a more specific path' if os.environ.get('NOVACODE_LANG','zh').lower().startswith('en') else '目录超过 5000 项，请输入更具体的路径'))
    def row(e):
        entry_logical=os.path.join(raw_abs,e.name) if raw_abs!='/' else '/'+e.name
        try:
            resolved=_safe_guest_path(e.path,allowed)
            st=os.lstat(resolved)
            is_dir=os.path.isdir(resolved)
        except (OSError,ValueError):
            return None
        return {'name':e.name,'path':entry_logical,'directory':is_dir,'size':st.st_size if not is_dir else None,'mtime':int(st.st_mtime)}
    rows=[r for r in (row(e) for e in entries) if r is not None]
    print(json.dumps(sorted(rows,key=lambda r:(not r['directory'],r['name'].lower())),ensure_ascii=False))
except (OSError,ValueError) as error:raise SystemExit(str(error))
