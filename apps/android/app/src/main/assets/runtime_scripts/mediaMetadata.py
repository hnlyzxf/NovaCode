import json,mimetypes,os,stat,sys
def _open_safe_target(raw,allowed_prefix=None):
    en=os.environ.get('NOVACODE_LANG','zh').lower().startswith('en')
    err_pseudo=('Accessing system pseudo-filesystem paths is not allowed' if en else '不允许访问系统伪文件系统路径')
    err_loops=('Too many levels of symbolic links' if en else '符号链接层级过深')
    err_reg=('Only regular files can be read' if en else '只能读取普通文件')
    def forbidden(p):return p in ('/proc','/sys','/dev') or p.startswith(('/proc/','/sys/','/dev/'))
    norm_raw=os.path.normpath(os.path.abspath(raw))
    if allowed_prefix:
        prefix=os.path.normpath(os.path.abspath(allowed_prefix)).rstrip('/')
        if not prefix.startswith('/proc/1/root/') or len(prefix)<=len('/proc/1/root/') or os.path.islink(prefix):
            raise ValueError(err_pseudo)
        if norm_raw!=prefix and not norm_raw.startswith(prefix+'/'):
            raise ValueError(err_pseudo)
        rel=norm_raw[len(prefix):].lstrip('/')
        base_path=prefix
    else:
        if forbidden(norm_raw):raise ValueError(err_pseudo)
        rel=norm_raw.lstrip('/')
        base_path='/'
    o_dir=getattr(os,'O_DIRECTORY',0)
    base_fd=os.open(base_path,os.O_RDONLY|o_dir|os.O_CLOEXEC)
    cur_fd=-1;dir_stack=[];cur_parts=[]
    try:
        cur_fd=os.dup(base_fd)
        stack=[s for s in rel.split('/') if s and s!='.']
        hops=0
        if not stack:
            return ('dir',base_path,-1)
        while stack:
            seg=stack.pop(0)
            if seg=='..':
                if allowed_prefix and not dir_stack:raise ValueError(err_pseudo)
                if dir_stack:
                    os.close(cur_fd);cur_fd=dir_stack.pop();cur_parts.pop()
                continue
            cur_path=(base_path.rstrip('/')+'/'+'/'.join(cur_parts)) if cur_parts else base_path
            nxt_path=(cur_path.rstrip('/')+'/'+seg) if cur_path!='/' else '/'+seg
            if not allowed_prefix and forbidden(nxt_path):raise ValueError(err_pseudo)
            st=os.lstat(seg,dir_fd=cur_fd)
            if stat.S_ISLNK(st.st_mode):
                hops+=1
                if hops>40:raise ValueError(err_loops)
                target=os.readlink(seg,dir_fd=cur_fd)
                joined=target if os.path.isabs(target) else os.path.join(cur_path,target)
                norm_t=os.path.normpath(joined)
                if allowed_prefix:
                    if norm_t!=base_path and not norm_t.startswith(base_path+'/'):raise ValueError(err_pseudo)
                    rel_t=norm_t[len(base_path):].lstrip('/')
                else:
                    if forbidden(norm_t):raise ValueError(err_pseudo)
                    rel_t=norm_t.lstrip('/')
                os.close(cur_fd)
                for dfd in dir_stack:os.close(dfd)
                dir_stack.clear();cur_parts.clear()
                cur_fd=os.dup(base_fd)
                stack=[s for s in rel_t.split('/') if s and s!='.']+stack
                if not stack:return ('dir',base_path,-1)
            elif not stack:
                if stat.S_ISDIR(st.st_mode):
                    return ('dir',nxt_path,-1)
                if not stat.S_ISREG(st.st_mode):raise ValueError(err_reg)
                fd=os.open(seg,os.O_RDONLY|os.O_NONBLOCK|os.O_NOFOLLOW|os.O_CLOEXEC,dir_fd=cur_fd)
                try:
                    fst=os.fstat(fd)
                    if not stat.S_ISREG(fst.st_mode):raise ValueError(err_reg)
                except BaseException:
                    os.close(fd);raise
                return ('file',nxt_path,fd)
            else:
                nxt_fd=os.open(seg,os.O_RDONLY|o_dir|os.O_NOFOLLOW|os.O_CLOEXEC,dir_fd=cur_fd)
                dir_stack.append(cur_fd);cur_parts.append(seg);cur_fd=nxt_fd
        return ('dir',base_path,-1)
    finally:
        if cur_fd>=0:
            try:os.close(cur_fd)
            except OSError:pass
        for dfd in dir_stack:
            try:os.close(dfd)
            except OSError:pass
        os.close(base_fd)
fd=-1
try:
    kind,p,fd=_open_safe_target(sys.argv[1],sys.argv[2] if len(sys.argv)>2 else None)
    if kind=='dir':
        print(json.dumps({'size':0,'mime':'inode/directory'}))
        sys.exit(0)
    s=os.fstat(fd)
    m=mimetypes.guess_type(p)[0] or ''
    if m in ('','application/octet-stream'):
        try:
            with os.fdopen(fd,'rb') as f:
                fd=-1
                b=f.read(8192)
            if b and b'\x00' not in b:
                try:b.decode('utf-8');m='text/plain'
                except UnicodeDecodeError as e:
                    if len(b)==8192 and e.start>=len(b)-3:m='text/plain'
        except OSError:pass
    print(json.dumps({'size':s.st_size,'mime':m}))
except (OSError,ValueError) as error:raise SystemExit(str(error))
finally:
    if fd>=0:
        try:os.close(fd)
        except OSError:pass
