# Contrat API interne PhoenixVM

## Versionnement

La version courante du contrat est `2`. Les clients doivent négocier avec `supportsApiVersion(version)` avant d'utiliser une version donnée. La version minimale encore acceptée est `1`.

Les méthodes de cycle de vie restent des opérations explicites : `create`, `start`, `stop`, `pause`, `resume`, `snapshot`, `restore`, `delete`, `clone`, `export` et `importPackage`. `metrics(id)` est indexée par l'identifiant VM et conserve `null` lorsque le runtime ne fournit pas une mesure fiable.

## Événements

Un client peut appeler `registerEventListener` puis `unregisterEventListener`. Les événements sont des `VmEvent` immuables avec `vmId`, `type`, `timestampMs` et un message borné par le producteur. Le désabonnement doit être effectué lorsque le client est détruit afin de ne pas conserver une référence de listener.

Le bus transmet les erreurs d'un listener sans interrompre les autres listeners. Le contrat ne prétend pas fournir une file persistante : un client qui se connecte après un événement ne reçoit pas rétroactivement cet événement. La récupération d'état doit utiliser `VmManager`/`metrics` et le plan de recovery.

## Limite actuelle

Cette API est une surface Kotlin locale. `VmIpcRequest`/`VmIpcResponse` définissent une enveloppe JSON versionnée, orientée lignes, bornée à 64 KiB par trame et validant les identifiants avant dispatch. `VmIpcServer`/`VmIpcClient` fournissent maintenant un transport `LocalSocket` app-private sans port TCP, avec timeout, rejet des trames surdimensionnées et réponse d'erreur bornée. `VmRuntimeService` démarre ce serveur avec un contrôle des credentials du pair : seul l'UID Android de l'application est accepté. Le dispatch public est volontairement limité à `start`, `stop`, `pause`, `resume`, `reboot`, `status` et `metrics`; les opérations de mutation de fichiers et de packages ne sont pas exposées par ce canal. La compatibilité desktop et l'autorisation inter-application ne sont pas déclarées.
