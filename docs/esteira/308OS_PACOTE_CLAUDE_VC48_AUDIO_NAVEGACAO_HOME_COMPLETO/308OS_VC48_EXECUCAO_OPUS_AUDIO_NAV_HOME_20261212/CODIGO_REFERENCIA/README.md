# Código de referência (compilável, PURO) — não é patch pronto de produção

Este diretório contém políticas Java 8 puras e um smoke independente. Serve para o Claude iniciar os testes RED/GREEN e adaptar aos contratos reais do checkout. Não grava nada, não importa Android, não liga áudio e não simula evento Waze real.

Compilar em Linux/macOS:

```sh
mkdir -p /tmp/308os-vc48-ref-check
javac -d /tmp/308os-vc48-ref-check \
  CODIGO_REFERENCIA/br/os308/shell/media/NativeAudioBootPolicy.java \
  CODIGO_REFERENCIA/br/os308/shell/navigation/NavigationUiPolicy.java \
  CODIGO_REFERENCIA/br/os308/shell/tests/PolicySmokeTest.java
java -cp /tmp/308os-vc48-ref-check br.os308.shell.tests.PolicySmokeTest
```

Usar JDK 8+; o projeto Android exige o seu JDK habitual (ver Gradle do repositório). O smoke garante apenas lógica pura, não integração Binder, NWD, Android Auto nem qualidade de áudio.
