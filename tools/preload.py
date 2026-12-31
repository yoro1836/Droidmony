#!/usr/bin/env python3
"""preload.py ZIP ADDRESS [ZIP ADDRESS ...] : adds the apps of HUAWEI's preload packages to app/src/main/assets/preload.json, the list of apps that Droidmony can fetch one by one.

ZIP is an update_full_preload_*.zip on this computer, ADDRESS where it lies on HUAWEI's server. What the list has from other packages stays; of each app the newest is kept.
Droidmony reads the list from the branch main on GitHub, so that a newer one needs no new version of the app. Into it go numbers, names, addresses and checksums, nothing out of the packages themselves."""
import concurrent.futures, hashlib, json, os, shutil, struct, subprocess, sys, tempfile, time, zipfile
TOP = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); OUT = os.path.join(TOP, 'app', 'src', 'main', 'assets', 'preload.json')
NAMES = {
    'cn.wps.mobileoffice.hap': 'WPS', 'cn.wps.office.hap': 'WPS Office', 'com.alibaba.wireless_hmos': '1688', 'com.alipay.mobile.client': '支付宝',
    'com.amap.hmapp': '高德地图', 'com.baidu.baiduapp': '百度', 'com.ctrip.harmonynext': '携程旅行', 'com.dragon.read.next': '番茄小说',
    'com.edrawsoft.mindmaster.pc': '亿图脑图MindMaster', 'com.fliggy.hmos': '飞猪旅行', 'com.jd.hm.mall': '京东', 'com.kuaishou.hmapp': '快手',
    'com.lemon.lvpro': '剪映专业版', 'com.phoenix.read.next': '红果免费短剧', 'com.quark.ohosbrowser': '夸克', 'com.qunar.hos': '去哪儿旅行',
    'com.sankuai.dianping': '大众点评', 'com.sankuai.hmeituan': '美团', 'com.sdu.didi.hmos.psnger': '滴滴出行', 'com.ss.hm.article.news': '今日头条',
    'com.taobao.idlefish4ohos': '闲鱼', 'com.taobao.taobao4hmos': '淘宝', 'com.tongcheng.hmos': '同程旅行', 'com.vip.hosapp': '唯品会',
    'com.sina.weibo.stage': '微博', 'com.wuba.life': '58同城', 'com.xunmeng.pinduoduo.hos': '拼多多', 'com.youku.next': '优酷', 'com.zwsoft.zwcad.PE': '中望CAD', 'yylx.danmaku.bili': '哔哩哔哩',
    'cn.wondershare.filmora.2in1': '万兴喵影', 'com.dingtalk.hmos': '钉钉', 'com.dingtalk.hmos.pc': '钉钉电脑版', 'com.edrawsoft.edrawmax.pc': '亿图图示', 'com.foxit.foxitpdfeditor': '福昕PDF编辑器',
    'com.haitai.htbrowser': '海泰浏览器', 'com.haozip2345.app': '2345好压', 'com.meitu.mtxxpro': '美图秀秀', 'com.photosir.himirage': '悟空图像',
    'com.ss.ohpc.ugc.aweme': '抖音电脑版', 'com.strato.webprinter': '智睦云打印', 'com.xunlei.thunder': '迅雷', 'com.xunlei.xmp': '迅雷影音', 'com.zuoyebang.homework': '作业帮'}

def module(p):
    with zipfile.ZipFile(p) as z: return json.loads(z.read('module.json'))

def package(tool, path, url):
    with zipfile.ZipFile(path) as z: i = z.getinfo('update.bin')
    with open(path, 'rb') as f: f.seek(i.header_offset); h = f.read(30)
    if i.compress_type != zipfile.ZIP_DEFLATED: sys.exit(path + ': update.bin is not deflated')
    at = i.header_offset + 30 + sum(struct.unpack('<HH', h[26:30])); d = tempfile.mkdtemp(); apps = []
    try:
        r = subprocess.run([tool, path, str(at), str(i.compress_size), str(i.file_size), d], capture_output=True, text=True)
        if r.returncode: sys.exit(path + ': ' + r.stderr)
        image = 0; parts = {}
        for w in (l.split(' ') for l in r.stdout.splitlines()):
            if w[0] == 'image': image = int(w[1])
            elif w[0] == 'app': parts[w[1]] = []; last = w[1]
            else: parts[last].append([int(x) for x in w[1:]])
        for n, ps in parts.items():
            f = os.path.join(d, 'app', n); files = sorted(x for x in os.listdir(f) if x.endswith(('.hap', '.hsp')))
            m = next(m for m in (module(os.path.join(f, x)) for x in files if x.endswith('.hap')) if m['module']['type'] == 'entry'); b = m['app']['bundleName']; name = NAMES.get(b)
            if not name:
                try: name = json.load(open(os.path.join(f, 'ag_config.json')))['appOperInfo']['appName']
                except (OSError, KeyError): name = ''
            apps.append({'bundle': b, 'name': name or n, 'version': m['app']['versionName'], 'code': m['app']['versionCode'], 'min': m['app']['minAPIVersion'], 'types': sorted(m['module']['deviceTypes']), 'url': url, 'folder': n,
                         'size': sum(os.path.getsize(os.path.join(f, x)) for x in files), 'files': {x: hashlib.sha256(open(os.path.join(f, x), 'rb').read()).hexdigest() for x in files}, 'parts': ps})
        return {'url': url, 'size': os.path.getsize(path), 'image': image, 'length': i.file_size}, apps
    finally: shutil.rmtree(d)

def main():
    ways = list(zip(sys.argv[1::2], sys.argv[2::2])); tool = os.path.join(TOP, 'build', 'preload'); os.makedirs(os.path.dirname(tool), exist_ok=True)
    if not ways or len(sys.argv) % 2 == 0: sys.exit(__doc__)
    subprocess.run(['clang++', '-std=c++20', '-O2', '-o', tool, os.path.join(TOP, 'tools', 'preload.cc'), '-lz'], check=True)
    with concurrent.futures.ThreadPoolExecutor(2) as x: done = list(x.map(lambda w: package(tool, *w), ways))
    packs = {p['url']: p for p, _ in done}; every = [a for _, l in done for a in l]
    try: old = json.load(open(OUT))
    except OSError: old = {'packages': [], 'apps': []}
    for a in old['apps']: # what the list has from other packages stays
        p = old['packages'][a.pop('package')]
        if p['url'] not in {u for _, u in ways}: packs[p['url']] = p; every.append({**a, 'url': p['url']})
    every.sort(key=lambda a: (a['bundle'], -a['code'], sum(p[1] - p[0] for p in a['parts']))); keep = []
    for a in every: # an older one stays only where a newer one does not run
        if not any(k['bundle'] == a['bundle'] and set(a['types']) <= set(k['types']) and k['min'] <= a['min'] for k in keep): keep.append(a)
    used = [u for u in packs if any(a['url'] == u for a in keep)]
    for a in keep:
        a['package'] = used.index(a.pop('url'))
        if a['name'] == a['folder']: print('no name:', a['bundle'], a['folder'])
    line = lambda x: json.dumps(x, ensure_ascii=False, separators=(',', ':'))
    with open(OUT, 'w') as f: f.write('{"format":1,"made":%d,"packages":[\n%s\n],"apps":[\n%s\n]}\n' % (time.time(), ',\n'.join(line(packs[u]) for u in used), ',\n'.join(map(line, keep))))
    print(len(keep), 'entries,', len({a['bundle'] for a in keep}), 'apps,', os.path.getsize(OUT), 'bytes')
main()
