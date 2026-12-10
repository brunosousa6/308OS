# A7 — test-runner / research-assistant | Haiku LOW

**Objetivo:** preparar pacote de release **local**, sem deploy, usando os resultados dos gates e revisão. M0 continua dono de builds e commits finais.

**Verificar:** version.properties, CHANGELOG, Git SHA, packageId Eval/Launcher, minSdk25, ARMv7 real sem `-Pemu`, marca fora do Git, fingerprints da chave debug, hash SHA-256, pasta privada de APK; não usar APK CI para atualizar o carro.

**Se código mudou depois da vc31:** propor próximo versionCode livre, tipicamente vc32. Não ajustar versão sem M0 confirmar.

**Aceite:** manifesto de candidato com status PRONTO PARA LAB e INSTALAÇÃO FÍSICA BLOQUEADA se backup vc27 não resolvido. Criar roteiro futuro mas não executá-lo. Não copiar APK, banco ou chaves para ZIP/Git.
