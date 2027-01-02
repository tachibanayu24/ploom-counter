#!/bin/sh
# CLUB JTの製品写真をローカルビルドに含めます。画像はリポジトリに追加しません。
set -eu
cd "$(dirname "$0")/.."
dest=app/src/main/assets/aura
mkdir -p "$dest"
tmp=$(mktemp "$dest/image.XXXXXX")
trap 'rm -f "$tmp"' EXIT
while read -r id sha; do
    curl --fail --silent --show-error --max-time 25 --retry 2 \
        "https://shop.clubjt.jp/online/images/products/651L${id}_03.webp" -o "$tmp"
    printf '%s  %s\n' "$sha" "$tmp" | shasum -a 256 -c -
    cp "$tmp" "$dest/$id.webp"
done <<'PHOTOS'
12 b18d712125a78595f809b94515a8ac32fc860c07822bfd971db8b3952c5f1cdd
13 bd143c94ab36fe0353ac7991cdc1e51ee4e7e3309b487945af6d53631bae73e8
14 11b9a9245e3fb849e7a1568eeca17f98951e1ccbc3e770c79665c17c58eff527
15 7f9fe7ee7ab09e5a62fadeedd20cfa57fe779eacce147ac0498a884b1096d7e3
46 a7efa04a566bd54d95c7fe895da4665eb4ab04e861395019bf8beb1681a172e4
PHOTOS
