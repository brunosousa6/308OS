# Agente B - 308 Audio (Sonnet, alto)

Responsavel: android/app/src/main/java/br/os308/shell/screens/audio/, media/NativeAudio*, NwdMediaControl, audio/; testes JVM. Executar 04_AUDIO_NATIVO. Priorizacao: (1) Desfazer FULL, incluindo mcu_eq e loudness; (2) consistencia transacional entre perfil UI e perfil boot; (3) leitura opcional tx7 read-only do valor ATIVO; (4) UI de bypass/efeito/prova; (5) testes boots/re/call. Nao reimplementar EQ completo no driver, nao remover apps NWD; provar o que realmente muda no som. Retornar resumo de arquivos, testes e eventuais bloqueios fisicos.
