# Entregar e desfazer

## Ondas 0 a 6: APK sobre a ROM 1.0

1. Guardar o APK instalado, com hash, e exportar preferências e viagens.
2. Instalar a versão nova pelo roteiro atual (`scripts/14_deploy_apk.ps1`), com a mesma assinatura.
3. Deixar tudo desligado por um trajeto (F15). Depois ligar uma função por vez.

| Problema | Primeira ação | Se persistir |
|---|---|---|
| Função nova incomoda | Desligar a chave dela | Voltar o APK anterior |
| Home não abre | Reinstalar o APK anterior pelo ADB | Launcher de fábrica |
| Android Auto piorou | Desligar a chave do canal de telefone | Voltar o APK anterior |
| Central reinicia | Voltar o APK e guardar a Caixa-preta | Parar a esteira e tratar o Bluetooth |

Voltar para um APK de `versionCode` menor pode exigir desinstalar a atualização. O que fica em `/system` continua sendo o vc103.

## Onda 7: ROM

Só com G1 a G7 cumpridos. Gravar, reler, comparar o hash, três partidas a frio.

- Não ligou normalmente: recovery pelo método físico provado em F01, e `3_RESTAURAR_original.zip`.
- Ligou com defeito: voltar a imagem 1.0.0 pelo mesmo caminho da instalação.
- **Sem F01 não há volta garantida se a central não ligar.** O Bruno dispensou F01 como portão em 25/12/2026; isso não é prova. Gravar só com autorização específica dele.
