import re, sys, time, urllib.request
C = "http://10.0.20.121:18400/upnp/control/mingusavtr"
A = "urn:schemas-upnp-org:service:AVTransport:1"
def e(s): return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace('"',"&quot;")
def soap(a, x):
    b = f'<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:{a} xmlns:u="{A}">{x}</u:{a}></s:Body></s:Envelope>'
    r = urllib.request.Request(C, data=b.encode(), headers={"Content-Type": 'text/xml; charset="utf-8"', "SOAPACTION": f'"{A}#{a}"'})
    try: return urllib.request.urlopen(r, timeout=8).read().decode(errors="ignore")
    except Exception as ex: return str(ex)
u = sys.argv[1]
meta = f'<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>test</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:video/mp2ts:*">{e(u)}</res></item></DIDL-Lite>'
soap("Stop", "<InstanceID>0</InstanceID>")
soap("SetAVTransportURI", f"<InstanceID>0</InstanceID><CurrentURI>{e(u)}</CurrentURI><CurrentURIMetaData>{e(meta)}</CurrentURIMetaData>")
soap("Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
for t in range(2, 32, 2):
    time.sleep(2)
    s = re.search(r"<CurrentTransportState>([^<]+)", soap("GetTransportInfo", "<InstanceID>0</InstanceID>"))
    print(t, "s:", s.group(1) if s else "sin respuesta")
soap("Stop", "<InstanceID>0</InstanceID>")
