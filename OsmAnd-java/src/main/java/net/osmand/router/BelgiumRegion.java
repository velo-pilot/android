package net.osmand.router;

import net.osmand.data.LatLon;
import net.osmand.util.GeoPolylineParserUtil;

import java.util.List;

/**
 * Outline of Belgium. The outlines of the maps (OsmandRegions) overlap at the borders, so they don't tell in which
 * country a border town is.
 */
class BelgiumRegion {

	/**
	 * OpenStreetMap relation 52411, simplified to about 50 m, as encoded polylines with 4 decimals: the border and,
	 * inside it, the German exclaves along the Vennbahn. Baarle-Hertog is left out: its enclaves are as small as a
	 * few houses.
	 */
	private static final String[] OUTLINES = {
			"uih^atm@flBm~AnLqIjCuA`CNxZuGHhAx@Vh@On@eAt@XpAgBlC_IPkFf@@lA_A`AbAJq@j@L^o@PNf@o@T^zBiDjC_AjAkAvBm@"
					+ "Nc@fAo@x@r@d@vFPLfAi@BXf@Bj@fA^jBj@t@V~@zBlCn@nBdAi@Rk@k@yDn@SZu@`@TRa@lBrAt@y@XXd@UHw@ZPh@S~@bARQpA"
					+ "t@Du@dAHZiA?PVWtArAb@BZe@NDCQZ?l@m@Lg@?TBOFPbAIJ`@r@b@b@vAh@HNXELx@v@pA?FUKu@XMq@{CXWRsApATd@_@h@Nb@"
					+ "m@Oa@j@eBdHqAtDmBMeLyBiF{@[`AqBPDfAmA\\EKcHFyISBMo@TWT}At@gAC_@^c@d@n@TQhA|@T[j@CbCaAHgAf@Lb@YfBgCn@U"
					+ "Ww@NQl@gD^}@l@Ov@iCVO~ClBFUUyAHSb@Od@l@xAuAGgCp@q@MSt@c@QcBnCKPf@vEmBRaAt@RNe@l@VDSMKHYKIHc@PNZsBHBt"
					+ "@gCv@iAG[PWKo@h@gAm@eAUqBOUQoEOK_@wCtCoBbA}ATE~AeDz@w@QqAZoBkAsBdA_BtDmDTm@Io@Pk@e@eBoAFcAd@]a@O_@?w"
					+ "@XqCYm@gA]]}@g@YiCSwBf@mAo@_@q@Ho@SKCgAg@qAk@PUn@[Ec@hAmBDyA_EcAsAIaAUSVs@UUb@gAd@LGiEy@mBkAcAOkBo@c"
					+ "CwA}C_B_Fg@o@]PUUDkAz@sB?YSId@mC]cA{AeA_@}AGuA_@a@SuA?uBzCmKGiCUg@i@B@i@c@q@]mBy@kBuA}@a@\\gB_AQg@@m@"
					+ "XKl@{Bf@u@j@QBg@iAsMvA{@F`@b@JhBkAlC_DhAk@dB}BfABbAuD^L`CcCv@JrAm@LqAV[XkAn@w@~@\\hAfCh@HZOhAaCFwCJ@f"
					+ "@kANEP^NOh@JPjAPqAOSKLQa@^eCGQl@a@}@kCPeAO_@A_A`@m@a@oC~BmCXZb@gAXwBPKx@R?Xl@B|A{@@jC\\`@r@s@HHZiA`@R"
					+ "Zg@JPn@k@j@uAz@lEEh@~@dBl@`Cz@]PNp@IjAl@|BgCR`@\\iAn@KdClB|@oBRFNy@z@KZcATFJeAhATF`@x@TVgATTt@yBRN~Ak"
					+ "CpBQ@]XH@s@nAPDo@dA^ReBvAv@NQR`@xCDdAgB~@Un@H?z@jDNRgB^m@~@xDz@y@Ii@nA_@DtA|AUbAm@@T`B`@bAqBp@GPg@lA"
					+ "Jf@i@?i@d@e@MUt@qBp@mDN_G`@@XYLi@d@UMUXe@d@\\r@{@DgAWoAPYp@yE\\uFpAeAh@oAb@?h@]v@oBSO@e@k@uCuAoBn@mA[e"
					+ "@QHQ_FSAu@uCLq@o@kE}@_Ai@cAHIYo@dASOq@`@YSc@Xe@S[FKkA}@Y\\I[KDo@u@oAF}@mA{@}BiB_C]NIMA{@SS~@wCCs@b@oB"
					+ "VSc@{ACg@NKWOLu@Eg@\\SBkAl@y@ReCT_@d@j@bAAz@l@LYb@LtAdC^nBPHDOJ`@VDbBrBtA_A\\d@~B}@Ee@SK[mA?a@QAMe@AwA"
					+ "u@}AK@?c@SYHoBWgA`@mCUc@DSc@e@Bk@Wc@HeAQ[Ly@Uk@Tq@Ci@WiAc@k@TqATYRf@TQF}@^cAb@FRSXkB_@}EeB_FnEgFhCmG"
					+ "Jn@bDcBjDwDC]SLI}@@g@N@Le@SYxAwALq@r@q@^Bb@]p@bAt@HFb@Fc@XNh@_@`@q@NaA`Ay@FPtGAJaAh@GFn@v@?l@g@LN|Bs"
					+ "@p@Rv@g@r@f@r@K|@XlB[b@v@A`@\\Ml@v@PYDf@`AP~@`Ad@nAj@GDVNS^Tv@uADy@zAs@bEAbAn@LMDiAb@@ZwANFLs@`@a@fBp"
					+ "Aj@[A}@n@KF_@RHVwAZa@^LDm@d@[RgBz@TCTWKC`@ZNWpBdAcF`@Zb@E@k@j@qBv@iAnAk@Pc@c@mE_@|AQYOTK_@kAf@YdB[SQ"
					+ "^[UWb@KUJIMc@PUGM~@{BPLhA]d@uCY?Fe@W[[\\BPs@j@}@oAUNg@c@c@p@m@L_BMFoA_B??e@Y[Bd@m@j@YMc@}A[~AO_@DY[KK"
					+ "g@q@CDq@]GJ}Aa@\\Sa@HqB^m@Ow@NIEy@NAFe@eBaAf@iAEo@a@y@BkAKqAr@uHg@y@HQy@q@AWj@uCfA[xAjABcAOiCY]_A[_AH"
					+ "Ee@XeCOu@D[[UTyCf@sC`@m@jA{@dAX_@eBf@BrAoGUeALWSgASFSgAbAU@j@XCJQQm@zAA@Rf@e@Vv@Ap@`@Ie@wEd@wASIJu@g"
					+ "@qAREG_@iLmc@z@M~@d@HQf@l@La@{@kAuAe@h@e@MQr@mBO?t@sA[{@URO_@ONq@cBPmBs@k@J]OoBJw@c@iAI{@[n@q@c@USHu"
					+ "Ao@a@NmAZLf@_At@[WGh@HHc@\\@T[V^j@}@VFrA_DBeEnANFe@n@?b@aE`Ak@`AmA`AqC~D[BTXGH{@q@}AYeCRm@]_@bCuDdBcA"
					+ "Wi@PWAYe@w@RUROFVVIp@wA~D{@|CFx@bAdAm@X@]mAEeDbDr@XcAb@a@bAPDv@j@GCQNMa@kDHq@Zi@BwASqDg@[Au@kCSMp@g@"
					+ "r@u@BErBe@tC[Nc@G}@sBMTu@USh@AyCqA]PqCbAPDsC`ADr@\\dAw@PaBSa@FyBZ}AE}@QUHe@OADm@`@w@Ci@zAoAhCgAx@kBd@"
					+ "IbB^pB~Cl@zBbA~@C`APVO|AjAxAvAvCb@BnE~BCf@b@x@Gq@`@EFTMl@RLFdAXGJ|D\\p@S|@hAq@~@LGWbAq@Z{AlDBZPOt@JLz"
					+ "@e@X`@|A@lAdB~Ab@FVPAXyCtDHvA|AVbBpBbDxBl@x@IX`@Lz@dBjA^eAb@Wb@uBb@eCEyCTm@Wc@MTcAg@k@@j@wJE}Cc@eGRu"
					+ "@V[lA~@^A|@qA`A_@rAXZc@zBdCx@JDcEPQz@lBPPZK`@_Al@g@QgAr@mA`Aq@t@If@gAJuApAG|@s@jC{@bBx@lBdEpA`IG\\Jf@"
					+ "pAfARJFS`@ZSrAPBBjA\\`@l@lEWNWzBBp@]RAXrA|@hB~Bz@HHXnAl@ZtAx@HnCxCpBNNc@PRnAcAPkBd@x@REWg@@k@NUf@n@nA"
					+ "aEk@oA\\{@nBWh@jAbBf@~@v@RhCbAl@X~Ar@}@Lu@YiAp@w@[yADk@OUNQIaAUc@?{BT@?k@nAy@LgCb@_C\\m@LqAj@SXNF\\tAAp"
					+ "@Xh@s@[OCi@Q[DWSwAJy@Oc@P{Am@aD^}@DsB_@uBq@s@@m@Qo@DsA]gAEoD_@kBXmCOsAPO@k@Oo@TsAQi@AeBSa@BWy@_B@a@Q"
					+ "KGq@x@sA|@qDL_BKcD`FsHIoGXqC_@kC[m@h@y@RFd@uACSd@a@@g@Wk@HgASsAp@}FQWJe@^YLgBn@uBEOZWC[N[IeBnA}AyEiU"
					+ "`@y@Bg@S]DYa@}Bh@_IaAeAe@oAZaBeAW_As@w@oA{@QCa@eAiBc@i@WDV{Dk@wGg@k@k@gBu@c@u@?eAaD?eAu@sFPkEOoBAwE_"
					+ "@eBJyAi@eACyAUi@?w@}@uECwBq@_AMyA`@}BUy@C}AXgAAmBMG[\\{@hBs@V_@Ma@h@]C_AgAs@t@kCBeA[y@r@YeAuDkAaBwA_B"
					+ "RoB{AQBYz@SM]Z]S^`BBzBuB`@iA~ASEk@yBq@s@gALcBq@_Ak@Mm@oEqCMe@MyDmAo@}EqUyA]sBdBL}C_GgCg@LiAqE[oC_FsO"
					+ "eIqIC_@z@VdBEzAaC`Ac@IYHoAQ}@RYO{@`@{BK}@F{DMMMqA@sD^_@j@LFi@TRf@It@o@p@TZgCGgCl@i@|@j@JnAbApABv@WnB"
					+ "zAAl@rCb@BtAjAvD}Bh@ElAz@hANh@VN`@Pc@JkBV_@bAt@|@LIhAu@hAg@xAqASk@d@_@bBE`B\\M\\Zz@|B@r@d@t@Z{AbDcBJ~B"
					+ "f@e@XVd@a@rE`BEfE^lD\\w@p@z@TIR]EoALo@h@a@hBr@f@G~@aBIaBViA~BQd@P~@nBDbBlBjAJt@l@dAlAo@`@lAjAHZVLg@r@"
					+ "m@tEfBp@?bAaAfAtAl@RT`AnAjAVr@F~DLXxBa@vB|AjFQAeBhAqEC{Br@wCDwBj@_A@w@Se@OkB\\aC\\s@~DeBzBwAdAuDfCwGpB"
					+ "RtC}D|@fAArBXz@~@XMqDdAm@`@f@n@xCt@L`@r@`ChBrAo@NJKj@Jf@`C~Ad@Jn@]PH`@|@FdB_@nAc@^@Vr@cAfGUnBsBhBRMo"
					+ "E|Cg@^v@^q@f@LX]|AHhAoCj@Hb@dCb@j@B`@p@KdA\\f@GP`@r@?^fAbAFd@x@\\zAHINqAr@qALcAIwCuAZBgCLiAzAsCO_@JmBQ"
					+ "y@z@{@JkBe@}EWy@`@sE[[]D_AkCF_Aj@OmA}@}AWw@_EZCt@iBMgB}@UFeDPk@Gi@RgAW}DXqA~@CX\\VmA~AaA`@w@t@Jr@i@jC"
					+ "iL`AsC^aCAeBz@{DAaAfBc@XeD_@aCIgCaA{@v@_Cz@]nEoFfF{Ez@AjCsAZc@fEj@C[T_@hA?WwALsAKaCvAw@cB}B_AYWc@`@s"
					+ "Bf@_Ad@WVu@tAKnCv@b@SbBJD}DSu@EsARaCWyAR_Bb@HOeBgA}APs@xCcEgAkEEkA`@qALgCjABUsAi@gAmBkBScDSYI{@tC}F~"
					+ "@ABs@v@]b@}AlAeAPyATWHw@XUZuBp@g@Tu@\\Q@Y^QV}@zAoBPy@nAiAf@AxBzGd@OJ^dB~Ah@hA\\?`BjAvAMXR\\e@p@Uh@_AfCW"
					+ "P[Ke@_A{@Ec@Pg@UQSw@MyAX_CWgA]n@Cg@gAeAmA@u@[s@u@B{A`AwA\\eBz@k@EgANgAQgAnAqC@gAhA{F|Aq@Va@JyBRw@hDgC"
					+ "ZkCl@cAfAu@l@l@n@ItBiAnF}Al@wBJkGjEpDp@HVn@LlAj@[f@}BxAuBAUj@{@t@}Br@QnAR~Ba@@vBZD^d@Bd@p@b@j@vCPGFm"
					+ "@LL\\_Bb@@F]WQ\\]NcAP?VsAtCVVc@\\V`@}BCy@s@{AwA[c@aAYEGwBVaEq@}IqAgI]m@IiBu@w@wBg@aA{Ag@wB`@uAV?Ny@k@o@"
					+ "FkAKYb@{@z@cEIIf@qAYs@tAwCv@_Al@TZ}@bA@t@oCoGoEiBn@m@fAoCcCoA{BU{Aq@h@QgA]Lq@aEiABJgBQCGm@TS[_Cg@q@T"
					+ "k@K[~AaBOoABwBPw@r@RO}DPARcARON}A\\NPWXcBSCA]RKe@yB^_@Uy@NSE]_@{@WLc@a@AYLIc@wC\\^L{@p@q@h@IMsDQeAs@uA"
					+ "HKIi@w@f@yAk@gAb@k@MEPSQQ}@}@^Ia@N{@k@eDHmApAmAWc@^_@H_Af@SrAsBh@mDYeCbAyAUeAh@u@W]_@AIo@q@eAj@e@q@w"
					+ "CK_C[?@a@OBUs@[C_AdAAk@k@cBFWq@Qa@sDu@LUQDg@_A}AK}Ao@z@y@k@QtBg@}@UsA_Bl@W~@|@dAEl@Nx@QrDsDl@c@Yi@cC"
					+ "kBiEYeCg@oAy@NQ]SBY^kBMoAoAaAeCa@Re@|@i@WOm@WMWkBFiBZ[}AmDm@`AsADEd@kBKATo@YSo@w@n@eAe@[sB_Al@@r@Zl@"
					+ "A`@e@FSa@SNl@z@w@dAp@x@uA|@Nl@b@RUb@]GBv@]@]rA?pAi@hADt@Sh@wAbAqAKw@e@UT_AeAYV[SCi@mA{@u@yBaDuDgAfBw"
					+ "@hCa@LMo@o@`@WI@|Ac@BeAnBJ`AQ^tB~HC|@]z@QAKt@PrDq@f@Os@g@E}@b@[y@kACe@To@gBe@j@eAg@s@b@Ox@N|Ac@p@g@G"
					+ "M|@cDb@_A`B@`@oCj@kA~@a@xAmATgB`CeA[gBx@Qf@H|@lAnAm@lBZpASZNtAGNl@fEe@R?TaAG_E|@qBFCOu@GO`BiBx@k@yA["
					+ "Ga@f@gBn@k@zAgB_@M{@TqAWm@[C]h@qAEKw@d@WJ_@_@oAu@Aq@`ABhBWnA]EEqAi@wAL_AKy@qBzBw@q@e@R[z@iAQYm@@[fAe"
					+ "BBo@Ki@q@e@AUTe@pAm@_B}@BoBSQy@tB[Y\\aAe@Q]Lu@|Ai@DOlBs@b@Df@Wv@YhDc@|@U|Bc@\\QhA@x@e@pAqAe@Wy@g@Ji@gC"
					+ "g@BiAcCkAyE]dAo@]eADQw@GPe@WAVQB_@]OTMOSLAmC]VgAKS_BgCbAE]a@HF\\eAPeA{AcAXWeA}@j@e@oB`@cBOoBi@Dc@aBt@"
					+ "wAEy@PmAa@eAa@Ge@X{@O[e@IyAJu@c@O]iAJm@Y_@@q@s@}@Gm@gBiAwAFQSc@dALrAgAv@kAhCy@f@g@So@XMc@iC~@k@gBP_A"
					+ "MG?m@SNs@yAS}BTMWc@@WeAmD_ARIk@SHYeCuAn@]K_@f@i@iASmAa@ZUS]cB_@NKo@uAr@_BzBJHK|@u@RWl@u@q@_AGwAgA]gB"
					+ "[g@Y?{@sEIiANC{@_BcFLoDmBe@s@{EMmAmB{@mD_@a@Wy@FaA}AuFMuCk@uBAkCSmAO?GqCuCv@iAw@cBTk@SMp@QJm@qC]c@qB"
					+ "nA@ZqAo@yCHC}Ak@u@CmKQuEy@eFm@_B]gCdEuAdCChAoA~AmFPeBp@eCRaCg@iBi@_APgCg@BoAe@eDXWuBt@qD[wBBo@lC{I^K"
					+ "hBbBZBDo@v@w@NiAT_@VxAd@jAp@FDd@~Cz@AkDl@sBrAuA?kC}AMWmDc@eAi@Kg@_AqBh@w@Ka@xAjA~B?Z]Bi@vBe@p@g@KF_C"
					+ "MkA}AaBs@d@_AfBe@R[Q?sAQ}@o@bAmA]QUD_AXq@rA_A@qAqAi@_@Dk@uBRq@M_BHk@]Sl@m@CiAkAeDe@~Bi@oAUCmB~Bs@s@c"
					+ "AZu@[YVs@gAOdAa@p@sAZq@x@i@Nk@fBGjBKLyAYMg@?aBa@o@g@GaAlAcAk@k@{DTaC[kBg@eAkC{ASJ]m@a@^q@gAJy@oAoAL}"
					+ "@\\^DWs@uA_@O?kAScAw@iB@u@NXGcDKCi@mC}@wBv@u@@eBg@s@?_@OY`@{AI_@mC{B[yAkA{@eA|@Cp@i@^_AKUq@QLAZMo@gAr"
					+ "@OsAM?@c@WOQ\\QiAWO[TUmAGT_@WQt@i@YG\\YIAo@IDOq@N_CW@Ag@OIi@r@k@Sa@h@q@M_@_CTw@OWDSf@Be@_BcAeB`@}@Oo@v"
					+ "@QBVTEZu@^Vg@iCB[FTJg@`@~@PgBCq@rAy@TsAp@aAd@}A{A~AGKQXDa@s@PHKMi@YAV_CVm@U}A[[Q\\Me@SL_@{@?o@]HYWPaD"
					+ "k@qHqFs@]^YvBqBDm@p@sBnEPVKZYJEOSb@Pj@EZm@n@NN{@x@@v@OJNd@MTm@w@e@r@eD|Bi@|ACv@{AlBg@bBcBoAkBeEeBWoB"
					+ "wC_DyAoE`AqBiByBmAqC]ST_@SsDl@eB`A`@pDu@xBA~BqBfEaCcA{@n@OhAi@Bu@gAyBI_BaESbAB`G}@n@]rBAhAWTYhB[n@]D"
					+ "m@bBl@zBIHj@`BYrFwAdANhCi@dBrB`DG`CeAVQj@j@xBn@pACp@\\lD~@hAMh@gAvASg@[KsAx@a@|@yBjA?v@_@RQcAe@vAy@^u"
					+ "@OaArAUjAy@j@i@Bw@e@sAHqA_A}@{BqCu@e@aAIq@`@_BCkAc@g@cBOe@kAGu@IFa@m@{BGgB}@}CIkB}@qCaCuAh@[IsBgFsDu"
					+ "DaCO}A{A{FbDOtAb@tCLfDsAfDeAz@OlAb@rAvANn@jAVfJ[`CVxBKhAg@n@{AVW_@_AW}BaE]GmAb@Yn@GvAXrBXfIwCtA][[`B"
					+ "_@`@KIy@|Ck@Va@fAWGqAl@e@]cAxA[Cs@vBw@D_D`EqA[_Az@_AFi@h@u@zAWnAJ?EzFx@`As@|@\\fAHfHeBtMo@hBdE|@B`@a@"
					+ "z@_BUD`@a@v@aAU]VQa@_@LoAmBy@Sg@X}@SuArEf@^CLi@_@{AxDG~BXpDEf@T~@Qh@TjAKpDJXc@lADv@Qn@u@Sa@l@e@lFSBF"
					+ "t@f@vAGd@LfBXl@JfBTv@AdBlB~DR~BuAEFZ]P^pA]NH`AjA`AaBlF}C?wB~@zAlELnC\\tBpBhEtApAoFlAh@hC|ApCCfDr@~CBd"
					+ "C{G`Hz@lDmC~A}C|@OOCjALzCxAzBCN~@z@CV\\t@`BjCrBvALQPRBWpAn@EnDQ@s@|BIMi@t@EOQp@~A|AU`AH@E^RFAX^d@KvAf"
					+ "AfAHrAQ|Bg@LBpBkAM_E{EcCyAeCCcH~A}FCKj@Hx@c@vAZjAyAl@HdBQFE|@MBBZVHgAnG}@q@KRIM_AtANz@iBq@e@ZL`@u@Pg"
					+ "@hA]_@[bAMQ[^CU{AbA?e@c@HKo@gAn@}@_AOb@Yi@Ef@Yc@QX]a@Yl@qA{C{@hBkAmCTg@s@}@Fk@q@}@_@qB]k@XcE{@DcBcAu"
					+ "@kAq@wBoAcA{A]eAZe@I}@_AWiCFy@bAeCFy@[mAmAkAu@MkBZwAk@{AwAcBgD_Au@w@Ko@g@iAGe@cBUiB[e@u@?q@f@kA|BOtB"
					+ "l@zAb@Rp@zCEtAYjA}@~@e@@gDmDw@sBwB{@Uq@QgCc@_AgDuBoBwD_Au@yEXu@WsCaDs@Ou@\\[f@_AfG]Zy@AuC_DeCwAmCc@gA"
					+ "Pq@e@Ms@HuAx@qCVkBMuAg@w@w@O{CxA_As@e@cBu@McAl@oAzBs@Xe@Qu@qAi@cDFuA~@mDDw@aAiCcAm@iAIq@d@w@hCHlEMv@"
					+ "{@bAyA?s@[o@sAwBcCq@sASmAGkEOo@m@g@yAGq@g@kAgEuDbKcAk@e@pBi@OYRa@t@Cb@e@LWj@E^xAxCh@Xl@G@VqAvCFHIPf@"
					+ "v@ZIb@jAJfCn@lB^Zb@tC}@PEd@u@o@ENa@}@mA@N^Ib@COi@F?n@ZIK\\Dv@aBJQOHk@m@mC_@dCeBiAgB|DO~EQQMjAs@nAOdAf"
					+ "@p@Pz@d@Fc@\\DvAPDFbAO^T~@M@JlBVfB|@fBa@XGdCYEAfBXTUjAa@h@XjBEz@PHNnAe@DWfBIdC^|BqDdDKwAeAZeB~HeKtn@{"
					+ "LlBqBa@sAJy@]CRs@ECQi@CGTkAJ{AfFOAA^aE~GyC`EqB~@wAbPKjB^CfAnBfALfCpFp@jMdAVr@j@EdBvG|H{AhLqDf^b@JPQf"
					+ "AbAjAFr@xBGzKf@hKiBtSjBvNiClFaVcI}IdYl@hADvBtA|IlBpEgBrPuRt@uAlCuAfBmBv@gSj[}P_NuD{DcX|NFxSc@He@v@GK"
					+ "qAfBIYeCSMjC\\VlA`EbCnBx@tB|CdAh@I@Sx@g@j@R^Wv@^`@lAjCNVjAn@v@hJxTjOjTgATPdAh@OXu@`@hC[nCa@oAAgCSFMPL"
					+ "dBOh@c@a@c@vCKEa@d@w@W[lAUBAf@e@WITj@TGv@e@G?m@UKEZJTOIKVVn@^SB\\WJ?d@k@hA?lACTYC@~@VCCb@T\\DZWJ@b@Fn@"
					+ "VLLrA\\n@Xi@RTQXInBw@JHtAQRD\\Q~@^VM^HLa@jC`AjUb@nESP\\x@Gf@WVGbAw@`BEp@Ld@]j@GSYDAV_@FMHFPUFc@Ga@i@GZ{"
					+ "@KS`@]C[h@EUN_@_@_BU{Fz@o@Ao@VYGOLu@OQJ[Ka@XmAO]j@s@@{ATq@IQd@uAXOK}Af@GXkCLHLa@OMF[XXBSeBcBL~@PLG~@"
					+ "PTQ|@UP@T]GgFhAMS{Fp@m@gB{CcCt@aAOy@m@s@m@nBBl@gCO_Bw@qBKm@[WnABrDYvCy@P{@v@i@Oc@Ji@p@ShBc@lADdAm@xA"
					+ "@nAXVDd@Qn@Bl@QTBd@w@TCV]AUlCt@tGl@^Gz@Lr@|@jAl@O`B|@nBzInEjDn@zAj@Qd@pGPFJYzA|AvD|BFdChCjKfJ}@ZhGe@"
					+ "|AFf@|@z@L~ALJmA~EmBdY?pBKDOtCbEpWqOlB{MmJuDfEdBb_@SlEf@~AhBjCl@xLbKbc@Qh@dAbA\\qCWkBdBcB\\\\tA@DcAfA^W"
					+ "zAZDAo@zAIIlA|@NCNbAvB`G}CvSaXhAbClA}AdA_@Y|DdDnMp@xGQHDlBa@lDJ`@W\\[|HT`EoKbChA`hAzDyA|A{ArBqHde@ln@"
					+ "vS~l@CZL?dCvGb@`CHOt@pCx@l@`@jC^zGwApAn@pAb@|CmAfAPjBKLrAnF`@|@Z@ZjC|@rAQj@nDpCZbHz@JNh@vAz@MjBRbCNn"
					+ "ATI`@lCgDbC~@nA?rBl@TBp@fCs@G`Av@jAfAbF_@vB~@xCcAh@wAdCwB{F}A}@uA~AdClJlBrEEdAi@hA\\v@YnAPbAa@rBb@h@r"
					+ "@rCEVNJEtAgAjEBtAODBf@|@SInAE`@i@j@SvBk@^mERaKSmEwBo@hEkB|Ef@Xf@fAe@hCuCfCS`ATLqAvPLnATFMbCmArJyAjAI"
					+ "pCJ|As@TmCtJ@pGZTJv@gBfHHxA}@p@c@nAeC|MQSKb@vCpDhBgCLxA\\Nd@Yf@h@g@f@LfAWr@a@h@QGmAxDFv@tA`@^|@Ct@Yp@"
					+ "A~B~@TtArABvAgBzA\\pGvXsFxApp@qA~HP~A{Dt@q@~@Q|@q@`@|@hB?nAkBpAc@dCWh@}CbC_@rDo@`Am@EOiAYg@y@Xq@G]d@c"
					+ "AjDgAbAu@V[a@IwAq@}BBX{FnJ}JyOmCb@qCzDqBF}AYwGlFqBpEck@|b@uTrs@yh@tpAtAzJvB`L~CjM~CdKrDvJnFfLnFxJrIz"
					+ "MfEhNvGpPrIhWvBdIzEbWnFtRnFrN~H~OjRdk@vB~MjClMnFtRnFpNnF|S",
			"un|]wlwBWeIYuBDeA\\y@rA]\\PjBpDfAn@OCQx@q@m@sAlE",
			"gc|]emwBUaALq@Qs@PSOa@HMm@}@Gc@hBYf@uA@u@WiB\\wBSaJMw@g@m@cB[QwAPu@bA{@pAcD?oAo@gFHmAzFoDzAxAg@p@WpBZ"
					+ "pBPxKyBbJRf@Mf@Pl@Qj@LJWdBR~@q@lBPn@x@n@?n@t@[Hj@|@vAg@jB_@LUuAgAaASp@",
			"wlz]yqwB]Ky@iCcA_B?o@c@IH_AkAsEa@[YNo@{@]HSwAyAsDw@u@o@EgAu@BiA~@gFxA\\jB?|Ax@~BPRl@@Yt@vCfB@\\VJhA_@v"
					+ "Bd@dBzCbAXX^vAhAdAnAJB`@[|@{@pASjAFtAGl@wFGi@p@",
			"{yy]_zwBSAgA}AEwAhAq@XsAf@y@r@KJhACrEaAn@"
	};

	private static final double PRECISION = 1E4;

	private static double[][] outlines;

	private BelgiumRegion() {
	}

	/** Whether the middle of the segment is in Belgium. */
	static boolean contains(RouteSegmentResult segment) {
		LatLon middle = BrusselsRegion.getMiddle(segment);
		return contains(middle.getLatitude(), middle.getLongitude());
	}

	static boolean contains(double lat, double lon) {
		boolean inside = false;
		for (double[] outline : getOutlines()) {
			inside ^= BrusselsRegion.contains(outline, lat, lon);
		}
		return inside;
	}

	private static synchronized double[][] getOutlines() {
		if (outlines == null) {
			double[][] decoded = new double[OUTLINES.length][];
			for (int i = 0; i < decoded.length; i++) {
				List<LatLon> points = GeoPolylineParserUtil.parse(OUTLINES[i], PRECISION);
				decoded[i] = new double[points.size() * 2];
				for (int j = 0; j < points.size(); j++) {
					decoded[i][2 * j] = points.get(j).getLatitude();
					decoded[i][2 * j + 1] = points.get(j).getLongitude();
				}
			}
			outlines = decoded;
		}
		return outlines;
	}
}
