package com.l0gic0l.materialradar.radar

/**
 * The colors in which each weather service draws its pictures, in the order of what they stand for,
 * so that a picture can be turned back into numbers. Six hex digits a color, eight where it is partly clear.
 * NOAA's are fitted to its raw data, since the legends it prints leave parts of the scale out.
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

    /** NOAA reflectivity: every half dBZ from -30 to 75. */
    const val NOAA_DBZ =
        "81818b82808a848089858088867f87877e86887e858a7e848b7d838c7e7f8d807c8e82788f837490847191866d928869938966948a62958c5e968e5b978f57" +
            "9a925c9d9660a09965a39d6aa6a06ea9a473aca778afab7cb2ae81b4b286b7b58abab88fbdbc93c0bf98c3c39dc6c6a1c9caa6cccdabcfd1afd2d4b4cfd1b4" +
            "ccceb4c9cbb4c6c9b4c2c6b4bfc3b4bcc0b4b9bdb4b6bab4b3b8b4b0b5b5adb2b5aaafb5a7acb5a4a9b5a0a6b59da4b59aa1b5979eb5949bb58f97b48a94b2" +
            "8590b1808cb07c88ae7785ad7281ac6d7dab687aa96376a86074a75d71a6596fa5566ca4536aa45068a34d65a24963a14660a0435e9f4666a4486ea94b76ad" +
            "4e7eb25086b7538dbc5695c1599dc55ba5ca5eadcf5db1ca5cb5c65ab9c259bdbd58c2b857c6b456cab054ceab53d2a652d6a24bd69444d6863ed67737d669" +
            "30d65b29d64d22d63f1cd63015d6220ed6140ece140dc6130dbf120db7120caf120ca7110c9f100c98100b90100b880f0b840e0b800e0a7b0d0a770d0a730c" +
            "0a6f0b0a6b0b09660a09620a095e09226b083a78075386066b930584a0049dad04b5ba03cec802e6d501ffe200ffdd00ffd800ffd300ffce00ffca00ffc500" +
            "ffc000ffbb00ffb600ffb100ff9f00ff8e00ff7c00ff6a00ff5800ff4700ff3500ff2300ff1200ff0000f70000ef0000e80000e00000d80000d00000c80000" +
            "c10000b90000b10000b91a1ac13333c84c4cd06666d88080e09999e8b2b2efccccf7e6e6fffffffff1ffffe3ffffd6ffffc8ffffbaffffacffff9effff91ff" +
            "ff83ffff75fff669feed5efee552fddc46fdd33afcca2ffbc123fbb917fab00cfaa700f99f00f59800f19000ee8900ea8100e67900e27200de6a00db6300d7" +
            "5b00d3"

    /** NOAA wind along the beam: from about -110 knots (towards the radar) to 100, see [Scales.velocityAt]. */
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

    /** NOAA storm tops: every 500 feet up to 80,000. */
    const val NOAA_TOPS =
        "4bb5b64ab6b74ab6b74ab6b849b7b848b8b948b8ba48b8ba47b9bb46babb46babc40c0c23ac6c933cdcf2dd3d627d9dc21dfe21be5e914ecef0ef2f6020080" +
            "02008602008d0200930200990200a00200a60200ac0200b30200b90200c00200c60200cc0200d30200d90200df0200e60200ec0200f20200f9018301018901" +
            "018f01019501019b0101a10101a70101ad0101b30101b90102bf0202c50202cb0202d10202d70202dd0202e30202e90202ef0202f502807d018683018d8a01" +
            "939001999601a09c01a6a301aca901b3af01b9b601c0bc02c6c202ccc902d3cf02d9d502dfdc02e6e202ece802f2ee02f9f5028400008a0000900000960000" +
            "9d0000a30000a90000af0000b50000bb0000c20000c80000ce0000d40000da0000e00000e60000ed0000f30000f90000c0c0c0c3c3c3c6c6c6c9c9c9cdcdcd" +
            "d0d0d0d3d3d3d6d6d6d9d9d9dcdcdce0e0e0e3e3e3e6e6e6e9e9e9ecececefefeff2f2f2f6f6f6f9f9f9fcfcfca200bca400bea700bfa900c1ab00c3ae00c4" +
            "b000c6b200c8b500c9b700cbb900cdbc00cebe00d0c000d2c300d3c500d5c700d7ca00d8cc00dace00dcd000ded300dfd500e1d700e3da00e4dc00e6de00e8" +
            "e100e9e300ebe500ede800eeea00f0ec00f2ef00f3f100f5f300f7f600f8f800fafa00fcfd00fdff00ff"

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

    /** Lightning density on nowCOAST, from 0.1 to more than 300 strikes in 1000 km² a minute. */
    const val LIGHTNING = "ffffccffec78ffff00ffd600ffa400ff7800ff4500ff0000bc0025cc0066ff00ff8000804000c00000ff00c7ff00a26400ff00"
}
