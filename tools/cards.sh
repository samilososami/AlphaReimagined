#!/bin/sh
# Tarjetas de prueba para EraseTest, con la estructura de una ZV-E10: fotos en DCIM y vídeos XAVC con su ficha y su carátula.
# uso: cards.sh carpeta. Necesita exfatprogs, exfat-fuse (EXFAT=ruta de mount.exfat-fuse), dosfstools, mtools y ser root.
set -e
D=$1; T=$(mktemp -d); mkdir -p "$D"; EXFAT=${EXFAT:-mount.exfat-fuse}
python3 - "$T" <<'PY'
import os,sys,random
r=random.Random(7); t=sys.argv[1]
def put(p,n):
    p=os.path.join(t,p); os.makedirs(os.path.dirname(p),exist_ok=True); open(p,'wb').write(r.randbytes(n))
for i in range(1,61): put(f'DCIM/100MSDCF/DSC{i:05d}.JPG',r.randrange(20_000,900_000))
for i in range(1,31): put(f'DCIM/100MSDCF/DSC{i:05d}.ARW',r.randrange(500_000,2_000_000))
for i in range(61,81): put(f'DCIM/101MSDCF/un nombre bastante largo de foto {i}.JPG',r.randrange(1,300_000))
for i in range(1,7): put(f'PRIVATE/M4ROOT/CLIP/C{i:04d}.MP4',r.randrange(2_000_000,9_000_000)); put(f'PRIVATE/M4ROOT/CLIP/C{i:04d}M01.XML',2_100); put(f'PRIVATE/M4ROOT/THMBNL/C{i:04d}T01.JPG',14_000)
PY
rm -f "$D/exfat.img" "$D/fat32.img"; truncate -s 160M "$D/exfat.img"; truncate -s 300M "$D/fat32.img"
mkfs.exfat -c 32K "$D/exfat.img" >/dev/null; mkfs.vfat -F 32 -s 8 "$D/fat32.img" >/dev/null
# Se copia en dos veces, borrando algo entre medias: así quedan huecos y archivos partidos en varios trozos.
M=$(mktemp -d); L=$(losetup -f --show "$D/exfat.img"); "$EXFAT" "$L" "$M"
head -c 3000000 /dev/urandom > "$M/hueco1"; cp -r "$T/PRIVATE" "$M/"; head -c 700000 /dev/urandom > "$M/hueco2"; mkdir -p "$M/DCIM/100MSDCF"; cp "$T"/DCIM/100MSDCF/*.ARW "$M/DCIM/100MSDCF/"; rm "$M/hueco1" "$M/hueco2"
for f in "$M"/DCIM/100MSDCF/DSC0000[1-9].ARW; do rm "$f"; done; cp -r "$T/DCIM" "$M/"; sync; umount "$M"; losetup -d "$L"; rmdir "$M"
export MTOOLS_SKIP_CHECK=1; mcopy -s -i "$D/fat32.img" "$T/PRIVATE" "$T/DCIM" ::
for n in 03 09 15 21; do mdel -i "$D/fat32.img" "::DCIM/100MSDCF/DSC000$n.ARW"; done; mcopy -o -s -i "$D/fat32.img" "$T/DCIM" ::
rm -rf "$T"
