# APK Estudo

Projeto Android nativo (Java) para exportar os arquivos internos de um APK selecionado. Lista apps lançáveis instalados e também permite escolher um `.apk` pelo seletor do Android. Exporta um ZIP com o conteúdo do pacote e tenta gerar Smali a partir dos DEX.

## Limites técnicos
- Não recupera o código-fonte original Java/Kotlin, comentários ou estrutura do projeto.
- O resultado é bytecode DEX/Smali + manifesto binário, recursos e assets.
- O Android pode impedir a leitura direta do APK instalado; nesse caso, use a opção de selecionar o arquivo APK.
- Use somente em aplicativos seus ou para os quais tenha autorização.

## Gerar APK
Abra a pasta no Android Studio (JDK 17, Android SDK 35) e execute `assembleDebug`. Ou envie o projeto para um repositório GitHub e execute o workflow `Build APK`; o artefato gerado será `app-debug.apk`.
