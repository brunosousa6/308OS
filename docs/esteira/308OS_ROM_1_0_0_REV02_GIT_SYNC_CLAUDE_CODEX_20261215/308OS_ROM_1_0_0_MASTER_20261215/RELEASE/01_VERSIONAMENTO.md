# Versao 1.0.0 / versionCode e tags

`android/version.properties` na base: 0.15.0-alpha, vc51. Para a serie 1.0, reservar `VERSION_MAJOR=1`, `MINOR=0`, `PATCH=0`. RC1 suffix `-rc1`, RC2 `-rc2`, etc. VersionCode sempre **maior** que tudo que ja foi instalado/testado (sugestao iniciar vc100 se livre; nao usar automaticamente). Final: limpar `VERSION_SUFFIX=` mantendo `versionCode` maior que o ultimo RC. Como codigo de versao e monotonic, instalacao do final sobre um RC precisa do vc final > RC. Se o projeto usa vc diferente, decidir os valores apos inspecao do aparelho.

Tag unica `v1.0.0` criada APENAS apos release final testado. Nao reusar tag, nao mudar APK em `system.img` depois que gerar manifesto. `ro.308os.rom=7.1-1.0.0-native` (regex atual aceita), `ro.308os.apk=...` se adicionar apenas com guarda/proveniencia. `BuildConfig.GIT_SHA` coincide com commit de build. Assinatura APK a mesma que o instalado.

Final precisa indicar `variant = NATIVE_GOC_DUALPASS` e `app_version = 1.0.0` mas usuario nao deve confundir versao Android 7.1 com versao produto ROM 1.0.0. Preferir tela Sobre: 308OS 1.0.0, Android 7.1 (base), ROM Native (GOC patch), perfil CAN Peugeot Raise.
