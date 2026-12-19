# C26 / D4 — Troca de assinatura: plano e roteiro (ADIADO)

Decisão do Bruno (19/12/2026): D4 = adiar. Só plano e roteiro; nada executado. Não bloqueia a 1.1 pessoal.

## Plano
1. Chave própria gerada no PC (keytool, RSA 4096, validade 30 anos), guardada FORA do Git (pasta de backups + cópia offline). Senha fora de arquivos versionados.
2. `android/app/build.gradle`: `signingConfigs.release` lendo caminho/senha de variáveis de ambiente; `buildTypes.release` com `debuggable false`. Sem chave = build de release falha com mensagem clara (o debug segue igual).
3. Versão: mesmo applicationId `br.os308.shell`; versionCode maior que o instalado.

## Roteiro (troca exige desinstalar uma vez)
1. Backup: `tar` dos dados do app (`app_*.tar`, como em 18/12) e cópia do APK debug instalado.
2. Exportar no app: preferências, viagens/consumo, calibração (fator e janelas), diário, respostas prontas. Conferir o arquivo exportado campo a campo no PC.
3. `adb uninstall br.os308.shell` (tira o update de /data); instalar o APK assinado com a chave própria.
4. Importar o arquivo; conferir campo a campo (mesma lista do passo 2).
5. Volta: desinstalar e reinstalar o APK debug + restaurar o `tar`.

## Pendente para executar
- Exportar/importar completos no app (hoje não cobrem tudo) e ensaio no emulador com dados (aceite do C26).
- Decisão do Bruno de executar (risco: perder dados se o export falhar).
