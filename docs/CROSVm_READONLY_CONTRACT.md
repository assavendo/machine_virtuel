# Contrat crosvm pour les partages read-only

## Décision PhoenixVM

PhoenixVM refuse actuellement un partage `readOnly` dans le builder crosvm lorsque la commande utilisée est `--shared-dir`. Cette décision est fail-closed : le dossier hôte ne doit jamais être exposé en écriture alors que la configuration demande une exposition en lecture seule.

La documentation officielle crosvm décrit `--shared-dir` avec les champs `src:tag` et les options `type`, `uidmap`, `gidmap`, `timeout`, `cache`, `writeback`, `rewrite-security-xattrs` et `ascii_casefold`. Elle ne définit pas d’option `readonly` pour ce contrat. Le builder PhoenixVM ne doit donc pas inventer `readonly=on` dans cette chaîne.

crosvm documente également `--pmem-ext2` comme un partage de répertoire en lecture seule. Cette voie crée toutefois un périphérique ext2 expérimental, avec un montage guest `/dev/pmem0`, et ne fournit pas le même périphérique virtio-fs ni le même montage par tag. Elle ne peut pas remplacer silencieusement `--shared-dir` sans modifier le modèle VM et le contrat guest.

## Sources vérifiées

- https://crosvm.dev/book/devices/fs.html — documentation officielle crosvm virtio-fs et `--shared-dir`.
- https://chromium.googlesource.com/chromiumos/platform/crosvm/+/master/src/main.rs — parser officiel de `shared-dir` et liste des options acceptées.
- https://crosvm.dev/book/devices/pmem/pmem_ext2.html — documentation officielle de l’alternative expérimentale `--pmem-ext2` en lecture seule.

## Condition de réouverture

Le support crosvm read-only pourra être implémenté lorsque le runtime Android embarqué fournira soit une option officiellement supportée pour `--shared-dir`, soit un mode PhoenixVM explicite pour `--pmem-ext2` avec configuration du montage guest, tests et documentation séparés.
