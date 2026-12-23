package com.l0gic0l.materialradar.radar

/**
 * The colors in which each weather service draws its pictures, in the order of what they stand for,
 * so that a picture can be turned back into numbers. Six hex digits a color, eight where it is partly clear.
 * Taken from the services' own legends. On NOAA's the numbers are printed a little to the right of
 * where they belong; the sharp steps of the scale at 50, 60 and 70 dBZ show where that is.
 */
internal object Legends {
    /** Iowa Environmental Mesonet reflectivity: -32 dBZ and up in steps of half a dBZ. */
    const val IEM_DBZ =
        "85718f85728f86738d87758b87768b887789897987897a878a7b858b7d848b7e848c7f828d81808d82808e837e8f847c8f857c90877b918879918979928b77938d7596915398" +
            "94579b975b9d9a60a09d64a3a068a5a36da8a671aaa976adac7ab0af7eb2b283b7b88cbabb90bdbe94bfc199c2c49dc4c7a2c7caa6cacdaaccd0afd2d4b4cfd2b4c9ccb4c6c9" +
            "b4c3c7b4c0c4b4bdc1b4b9beb4b6bbb4b3b9b4b0b6b4adb3b4aab0b4a4abb4a0a8b49da5b49aa2b497a0b4949db4919ab4949bb59098b48c95b38892b2808cb07c89af7886ae" +
            "7483ac7080ab6c7daa6779a96376a85f73a75b70a6576da44f67a24b64a14761a0435e9f415b9e4361a24568a6486faa4a76ae4d7db24f84b6518bbb5699c3599fc75ba6cb5e" +
            "adcf60b4d462bbd865c2dc67c9e06ad0e46fd6e868d6d759d6b352d6a24bd69043d67e3cd66d35d65b11d51811d11710cd1710c81610c4160fbc150fb7140eb3140eaf130eab" +
            "130da6120da2120d9e110c99110c95100c91100b880f0b840e0a800e0a7c0d0a770d09730c096f0c096b0b08660b08620a095e09327308467d085b88076f9207849d0698a806" +
            "adb205c1bd05d6c704ead204ffe200ffd800ffd300ffce00ffc900ffc400ffc000ffbb00ffb600ffb100ffac00ffa700ffa200ff9900ff9400ff8f00ff8a00ff8500ff8000ff" +
            "0000f80000f10000ea0000e30000d50000cd0000c60000bf0000b80000b10000aa0000a300009b00009400008d00007f0000780000710000fffffffff5ffffeaffffdfffffd4" +
            "ffffc9ffffbeffffb3ffff9dffff92ffff75fffc6bfdf960faf656f7f34bf4f040f1ed36efea2bece720e9e10be3b200ffac00fca400f79b00f49300ef8800ea8300e87900e2" +
            "7200dd6900db05ecf005ebf005eaf005dde005dce005dbe005cdd005ccd004bdc004bcc004bbc004aeb004adb0049ea0049da0049ca0038e90038d90038c90037e80037d8003" +
            "6f70036e70036d70025f60025e60024f50024e50024d50023f40023e40023d40013030012f30012020011f20011e203a67b53a66b53a65b53a64b53a63b53a62b5"

    /** NOAA reflectivity: every 0.4 dBZ from -25 dBZ. */
    const val NOAA_DBZ =
        "8d817f8d827b8e83778f857490867090876d918969928a65928b62938c5e948e5b958f579590539793559995599c985d9e9a61a09d65a2a069a5a26da7a570a9a874abaa78ae" +
            "ad7cb0b080b2b284b5b587b7b88bbaba8fbcbd93bfc097c2c39bc4c59fc7c8a3c9cba7cccdabced0afd1d3b3cfd2b4cdcfb4cacdb4c7cbb4c5c8b4c2c6b4bfc3b4bcc1b4babf" +
            "b4b7bcb4b4bab4b2b7b4afb5b4adb3b4aab1b4a8afb4a6acb4a4aab4a2a8b49fa6b49da4b49ba2b4999fb4969db4949bb59198b48d95b38992b2858fb1818db07d89af7987ae" +
            "7584ac7181ab6d7eaa697ba96578a86275a75f73a75d71a65a6fa5586da5556ba4536aa35068a24d66a24b64a14862a046609f435e9f4462a14669a5486fa94b75ad4d7cb14f" +
            "82b55188b8538fbc5595c0589bc45aa1c85ca8cc5dadce5cb1ca5bb4c65ab7c359babf59bebc58c1b857c4b456c8b155cbad54ceaa53d1a652d5a24dd69948d68e43d6823dd6" +
            "7738d66c32d6602dd65527d64922d63e1cd63317d62712d61c0ed4130dce130dc8130dc1120dbb120cb5110caf110ca8110ca2100b9c100b960f0b8f0f0b890f0a850e0a820e" +
            "0a7e0d0a7b0d0a780c0a740c09710b096e0b096a0a09670a0963090960090d6008216b083575074980065c8a0570950584a00497aa03abb503bfbf02d2ca01e6d400fadf00fd" +
            "df02fcdb06fad70af8d30df7d011f5cc15f3c818f1c41cf0c120eebd23edb927ebb52beab32decb229edb225efb222f1b21ef2b21af4b217f6b113f7b10ff9b10bfbb108fcb1" +
            "04feb101f90001f20202ea0303e30405db0606d40707cc0809c50a0abd0b0bb60c0daf0d0ea70f10a20f10a30e0fa40d0da50b0ca70a0ba80909a90808aa0607ab0505ad0404" +
            "ae0203af0101b00000fdf6fefbebfef8e0fef6d5fef4cafdf2bffdefb4fdeda8fdeb9dfce992fce787fce47cfce374fce574fce874fcea74fcec74fdee74fdf174fdf374fdf5" +
            "74fef774fefa74fefc74fefe75ffa700f9a000f69900f29300ef8c00ec8500e87f00e57800e27100de6b00db6400d75e00d4"

    /** NOAA storm-relative velocity: from about -99 knots (towards the radar) to 105, see [Scales.velocityAt]. */
    const val NOAA_VELOCITY =
        "7a04967704967404967105976e05976b05986805986505986205995f05995a05995405994e04994804994204993c04993603993003992a03992403991e02991c089b1c119e1d" +
            "1aa11d22a41d2ba61d34a91d3dac1e46af1e4fb21e57b51e60b81f6bbb2177bf2382c3248ec72699cb28a5cf29b1d32bbcd72dc8db2ed3df30dfe336e1e43ce1e443e2e549e3" +
            "e64fe3e656e4e75ce5e862e5e869e6e96fe7ea75e8eb7be8eb81e9ec87e9ec8deaed93eaed99ebee9fecefa5ecefabedf0b1eef1b4eeefa8f0dd9bf1cc8ff2ba82f3a976f597" +
            "69f6865df77550f96344fa5237fb402dfb3329f62e25f22a21ed251de92119e41c15e01811db130dd70f09d20a05ce0603c90303c40303bf0303ba0303b60303b10303ac0303" +
            "a70302a202029d02029802029402038f02038b02038602038203047e03047903047503057003056c030568030e670a1a6915266a20326c2a3e6d354b6f3f57704a6372556f73" +
            "5f7c746a8876748a76778a75788a75798a757a8a747b8a747c8a747d8a737e8a737f8a73808a7280886876855e6a83535e8049527d3e467b343b78292f761f23731417710a0b" +
            "6e00007400007900007e00008300008800008d00009200009700009c0000a10000a60000ac0000b20000b70000bd0000c30000c90000ce0000d40000da0000df0000e40304e6" +
            "0b10e8131ceb1b28ed2334ef2b40f1334cf33b58f64364f84b70fa537cfb5a85fc618cfc6893fc6e99fd75a0fd7ba7fe82aefe89b4fe8fbbff96c2ff9dc9ffa3c9ffa9c5ffb0" +
            "c1ffb6bdffbcb9ffc3b5ffc9b0ffcfacffd6a8ffdca4ffe2a0ffe19cffdd98ffd995ffd591ffd18dffcd89ffc985ffc581ffc17dffbd7affb876ffb472ffb06ffeab6bfea767" +
            "fea264fe9e60fd995dfd9559fd9055fc8c52fb864ef9844df6814bf27f49ef7c48ec7946e87644e57343e27041de6e3fdb6b3ed8683cd4653ad16238cd5e36c95b35c65833c2" +
            "5531bf522fbb4f2db74c2bb4492a"

    /** HRRR forecast rain: 0 dBZ and up in steps of 2.5 dBZ. */
    const val HRRR_RAIN =
        "eef8eae5f5e0d6efd0c7e9c0b4e1ada0d99b8ace8873c4765ab76940aa5d319a50228a44117b38006c2c00572300441bffe81affd710ffc505ffb700ffab00ffa000"

    /** HRRR forecast snow: 0 dBZ and up in steps of 2.5 dBZ. */
    const val HRRR_SNOW =
        "b4dae699ccdd81c0d566b3cc4ea6c43399bb1b8db30080aa0073a2006699005a91004d88003f7f00337700266e001a668d003bb80b4ed81b6ae53592df66b0cd8bc2"

    /** HRRR forecast freezing rain: 0 dBZ and up in steps of 2.5 dBZ. */
    const val HRRR_FREEZING =
        "ffeee6fee6dafedecffdd0bcfcc2aafcb499fca588fc9576fc8767fb7858fb694af7593ff24734ec382bde2b25d11e1fc4161cb61319a81016940b137c051067000d"

    /** HRRR forecast sleet: 0 dBZ and up in steps of 2.5 dBZ. */
    const val HRRR_SLEET =
        "f8f6faf3f1f7eeecf4e6e5f1deddedd5d5e9cacae3bebfddb4b4d7a9a7cf9e9ac89390c38885be7e79b87669af6e58a766499f5e3a98552a904e1c8a460d833f007d"

    /** RainViewer "Universal Blue" for rain: every dBZ from -10 to 75, with its opacity. */
    const val RAINVIEWER_RAIN =
        "6361591466635a1969665c1e6c685d246f6b5f29726e612e75706234787364397c75653e7f786744827b6949857d6a4e88806c548b826d598e856f5e928871649e93756eaa9e" +
            "7978b6a97e82c2b4828ccec08796d2c48ba0d6c88faadacc93b4ded097be88ddeeff6cd1ebff51c5e8ff36bae5ff1baee2ff00a3e0ff009ad5ff0091caff0088bfff007fb4ff" +
            "0077aaff0070a3ff00699cff006295ff005b8eff005588ff005180ff004e78ff004a70ff004768ffffee00ffffe000ffffd200ffffc500ffffb700ffffaa00ffff9f00ffff95" +
            "00ffff8b00ffff8100ffff4400fff23600ffe62800ffd91b00ffcd0d00ffc10000ffa80000ff8f0000ff760000ff5d0000ffffaaffffff9fffffff95ffffff8bffffff81ffff" +
            "ff77ffffff6cffffff62ffffff58ffffff4effffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff00ff00ff"

    /** The same for snow. */
    const val RAINVIEWER_SNOW =
        "cfffff00ceffff0ccdffff19ccffff26cbffff33cbffff3fcaffff4cc9ffff59c8ffff66c7ffff72c7ffff7fc6ffff8cc5ffff99c4ffffa5c3ffffb2c3ffffbfc2ffffccc1ff" +
            "ffd8c0ffffe5bffffff2bfffffffb8f8ffffb2f2ffffabebffffa5e5ffff9fdfffff98d8ffff92d2ffff8bcbffff85c5ffff7fbfffff78b8ffff72b2ffff6babffff65a5ffff" +
            "5f9fffff5b9bffff5898ffff5595ffff5292ffff4f8fffff4b8bffff4888ffff4585ffff4282ffff3f7fffff3b7bffff3878ffff3575ffff3272ffff2f6fffff2b6bffff2868" +
            "ffff2565ffff2262ffff1f5fffff1b5bffff1858ffff1555ffff1252ffff0f4fffff0c4bffff0948ffff0645ffff0242ffff003fffff003bffff0038ffff0035ffff0032ffff" +
            "002fffff002bffff0028ffff0025ffff0022ffff001fffff001bffff0018ffff0015ffff0012ffff000fffff000cffff0009ffff0006ffff0002ffff0000ffff"
}
