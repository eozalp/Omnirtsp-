package com.example

import com.example.data.model.CameraEntity
import com.example.data.model.ClipTriggerType
import com.example.data.model.CloudConfigEntity
import com.example.data.model.CloudProviderType
import com.example.data.model.CloudSyncStatus
import com.example.data.model.LocalSaveDestination
import com.example.data.model.MotionSeverity
import com.example.data.model.RecordedClipEntity
import com.example.data.model.RecordingMode
import com.example.data.model.RecordingScheduleEntity
import com.example.data.model.RtspTransport
import com.example.data.model.StreamQuality
import androidx.media3.common.Player
import com.example.engine.CameraDiscoveryEngine
import com.example.engine.CameraStreamRecorder
import com.example.engine.DeviceStorageExporter
import com.example.engine.EndpointKind
import com.example.engine.HubAccessScope
import com.example.engine.HubAlertSnapshot
import com.example.engine.HubCameraSnapshot
import com.example.engine.HubClipSnapshot
import com.example.engine.HubSystemHealth
import com.example.engine.NetworkEndpoint
import com.example.engine.OnvifPtzClient
import com.example.engine.PasswordStrength
import com.example.engine.RecordingSchedulerEngine
import com.example.engine.RemoteFolderLayout
import com.example.engine.RemoteHubBackend
import com.example.engine.RemoteHubServer
import com.example.engine.RemoteStorageProtocolClient
import com.example.engine.RtspStreamManager
import com.example.engine.StorageRetentionEngine
import com.example.engine.StorageTimelineEngine
import com.example.i18n.AppLocaleManager
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.Base64
import com.example.service.FloatingOverlayStateHolder
import com.example.service.SurveillanceKeepAliveService
import com.example.ui.components.ResizeCorner
import com.example.ui.components.baseWidthFromActualWidthDp
import com.example.ui.components.computeCoverFrameSizeForRotation
import com.example.ui.components.computeEffectiveContainerAspectRatio
import com.example.ui.components.formatRotationLabel
import com.example.ui.components.normalizeRotationDegrees
import com.example.ui.components.parseResolutionAspectRatio
import com.example.ui.components.resolveFloatingWindowSizeDp
import com.example.ui.viewmodel.CornerPosition
import com.example.ui.viewmodel.FloatingWindowState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun cameraEntity_initialization_hasValidDefaults() {
    val camera = CameraEntity(
      id = "cam_front",
      name = "Front Gate HD",
      rtspUrl = "rtsp://192.168.1.10:554/live",
      username = "admin",
      password = "secretPassword123!",
      transport = RtspTransport.TCP,
      quality = StreamQuality.MAIN_HD,
      motionSensitivity = 75
    )
    assertEquals("Front Gate HD", camera.name)
    assertEquals(RtspTransport.TCP, camera.transport)
    assertEquals("admin", camera.username)
    assertEquals("secretPassword123!", camera.password)
    assertEquals(75, camera.motionSensitivity)
    assertTrue(camera.isMotionDetectionEnabled)
  }

  @Test
  fun recordingSchedule_scheduleWindowEvaluation() {
    val schedule = RecordingScheduleEntity(
      id = "sched_night",
      name = "Night Perimeter Sentry",
      daysOfWeek = "MON,TUE,WED,THU,FRI,SAT,SUN",
      startHour = 22,
      startMinute = 0,
      endHour = 6,
      endMinute = 0,
      mode = RecordingMode.MOTION_ONLY,
      isEnabled = true,
      cloudBackupOnFinish = true
    )
    assertTrue(schedule.daysOfWeek.contains("MON"))
    assertTrue(schedule.daysOfWeek.contains("SUN"))
    assertEquals(RecordingMode.MOTION_ONLY, schedule.mode)
    assertTrue(schedule.cloudBackupOnFinish)
  }

  @Test
  fun recordedClipEntity_metadataIntegrity() {
    val clip = RecordedClipEntity(
      id = "clip_123",
      cameraId = "cam_front",
      cameraName = "Front Gate HD",
      timestamp = 1731333600000L,
      durationSeconds = 15,
      fileSizeMb = 6.8f,
      triggerType = ClipTriggerType.MOTION_ALERT,
      motionScore = 88,
      filePath = "/data/recordings/clip_123.mp4",
      cloudSyncStatus = CloudSyncStatus.LOCAL_ONLY
    )
    assertEquals(15, clip.durationSeconds)
    assertEquals(88, clip.motionScore)
    assertEquals(CloudSyncStatus.LOCAL_ONLY, clip.cloudSyncStatus)
    assertEquals(ClipTriggerType.MOTION_ALERT, clip.triggerType)
  }

  @Test
  fun cloudConfig_multiProviderSupport() {
    val gDriveConfig = CloudConfigEntity(
      provider = CloudProviderType.GOOGLE_DRIVE,
      bucketOrFolderName = "OmniView-Clips",
      autoSyncRecordings = true
    )
    assertEquals(CloudProviderType.GOOGLE_DRIVE, gDriveConfig.provider)
    assertTrue(gDriveConfig.autoSyncRecordings)

    val s3Config = gDriveConfig.copy(
      provider = CloudProviderType.AWS_S3_COMPATIBLE,
      endpointUrl = "https://s3.us-west-2.amazonaws.com",
      s3AccessKeyId = "AKIAIOSFODNN7EXAMPLE",
      s3SecretAccessKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
      s3Bucket = "surveillance-vault-prod",
      s3Region = "us-west-2"
    )
    assertEquals(CloudProviderType.AWS_S3_COMPATIBLE, s3Config.provider)
    assertEquals("AKIAIOSFODNN7EXAMPLE", s3Config.s3AccessKeyId)
    assertEquals("wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY", s3Config.s3SecretAccessKey)
    assertEquals("surveillance-vault-prod", s3Config.s3Bucket)
    assertEquals("us-west-2", s3Config.s3Region)

    val webdavConfig = gDriveConfig.copy(
      provider = CloudProviderType.WEBDAV,
      endpointUrl = "https://nextcloud.company.com/remote.php/dav/files/user/cctv",
      webdavUsername = "sec_admin",
      webdavPassword = "DavSecretPassword123!"
    )
    assertEquals(CloudProviderType.WEBDAV, webdavConfig.provider)
    assertEquals("sec_admin", webdavConfig.webdavUsername)
    assertEquals("DavSecretPassword123!", webdavConfig.webdavPassword)
  }

  @Test
  fun floatingWindowState_supportsCornersAndFreePositioning() {
    val defaultWin = FloatingWindowState(cameraId = "cam_1")
    assertEquals(200f, defaultWin.widthDp, 0.01f)
    assertEquals(CornerPosition.TOP_RIGHT, defaultWin.cornerSnap)
    assertNull(defaultWin.offsetX)
    assertNull(defaultWin.offsetY)

    val freeMoved = defaultWin.copy(
      offsetX = 120f,
      offsetY = 340f,
      cornerSnap = null,
      widthDp = 320f.coerceIn(130f, 540f)
    )
    assertNull(freeMoved.cornerSnap)
    assertEquals(120f, freeMoved.offsetX!!, 0.01f)
    assertEquals(340f, freeMoved.offsetY!!, 0.01f)
    assertEquals(320f, freeMoved.widthDp, 0.01f)
    assertEquals(4, CornerPosition.entries.size)
    assertEquals(4, ResizeCorner.entries.size)
  }

  @Test
  fun floatingOverlayStateHolder_managesMultipleWindowsAndResize() {
    FloatingOverlayStateHolder.closeAll()
    FloatingOverlayStateHolder.floatAllCameras(listOf("cam_a", "cam_b", "cam_c", "cam_d"), defaultWidthDp = 180f)
    val windows = FloatingOverlayStateHolder.floatingWindows.value
    assertEquals(4, windows.size)
    assertEquals(CornerPosition.TOP_LEFT, windows[0].cornerSnap)
    assertEquals(CornerPosition.TOP_RIGHT, windows[1].cornerSnap)
    assertEquals(CornerPosition.BOTTOM_LEFT, windows[2].cornerSnap)
    assertEquals(CornerPosition.BOTTOM_RIGHT, windows[3].cornerSnap)

    FloatingOverlayStateHolder.resizeWindow("cam_b", widthDp = 999f, offsetX = 50f, offsetY = 80f)
    val resizedB = FloatingOverlayStateHolder.floatingWindows.value.first { it.cameraId == "cam_b" }
    assertEquals(540f, resizedB.widthDp, 0.01f)
    assertEquals(50f, resizedB.offsetX!!, 0.01f)
    assertEquals(80f, resizedB.offsetY!!, 0.01f)
    assertNull(resizedB.cornerSnap)

    FloatingOverlayStateHolder.closeFloatingCamera("cam_a")
    assertEquals(3, FloatingOverlayStateHolder.floatingWindows.value.size)

    FloatingOverlayStateHolder.closeAll()
    assertTrue(FloatingOverlayStateHolder.floatingWindows.value.isEmpty())
  }

  @Test
  fun localAndSafStorageOptions_configAndClipTracking() {
    val defaultConfig = CloudConfigEntity()
    assertEquals(LocalSaveDestination.PUBLIC_MOVIES, defaultConfig.localSaveDestination)
    assertEquals("", defaultConfig.safFolderUri)
    assertEquals("", defaultConfig.safFolderDisplayName)
    assertTrue(defaultConfig.autoSaveToDeviceFolder)
    assertEquals(3, LocalSaveDestination.entries.size)

    val customFolderConfig = defaultConfig.copy(
      localSaveDestination = LocalSaveDestination.CUSTOM_SAF_FOLDER,
      safFolderUri = "content://com.android.externalstorage.documents/tree/primary%3ACamClips",
      safFolderDisplayName = "Device / CamClips",
      autoSaveToDeviceFolder = true
    )
    assertEquals(LocalSaveDestination.CUSTOM_SAF_FOLDER, customFolderConfig.localSaveDestination)
    assertEquals("Device / CamClips", customFolderConfig.safFolderDisplayName)

    val clipWithExport = RecordedClipEntity(
      id = "clip_local_1",
      cameraId = "cam_1",
      cameraName = "Front Gate",
      timestamp = 1731333600000L,
      durationSeconds = 10,
      fileSizeMb = 4.2f,
      triggerType = ClipTriggerType.MANUAL,
      filePath = "/data/user/0/com.example/files/recordings/clip_local_1.mp4",
      localExportUri = "content://com.google.android.apps.docs.storage/document/acc%3D1%3Bdoc%3D42"
    )
    assertEquals(
      "content://com.google.android.apps.docs.storage/document/acc%3D1%3Bdoc%3D42",
      clipWithExport.localExportUri
    )
  }

  @Test
  fun videoRotation_normalizesDegreesAndSyncsFloatingWindows() {
    assertEquals(0f, normalizeRotationDegrees(0f), 0.01f)
    assertEquals(0f, normalizeRotationDegrees(360f), 0.01f)
    assertEquals(270f, normalizeRotationDegrees(-90f), 0.01f)
    assertEquals(42.5f, normalizeRotationDegrees(402.5f), 0.01f)
    assertEquals("90°", formatRotationLabel(90f))
    assertEquals("42.5°", formatRotationLabel(42.5f))

    val cam = CameraEntity(
      id = "cam_rot",
      name = "Garden Cam",
      rtspUrl = "rtsp://192.168.1.55:554/stream",
      rotationDegrees = 90f
    )
    FloatingOverlayStateHolder.closeAll()
    FloatingOverlayStateHolder.updateCameras(listOf(cam))
    FloatingOverlayStateHolder.openFloatingCamera("cam_rot")

    val openedWin = FloatingOverlayStateHolder.floatingWindows.value.first { it.cameraId == "cam_rot" }
    assertEquals(90f, openedWin.rotationDegrees, 0.01f)

    // Free rotation update syncs both floating window and live camera state
    FloatingOverlayStateHolder.setRotation("cam_rot", -37.5f)
    val rotatedWin = FloatingOverlayStateHolder.floatingWindows.value.first { it.cameraId == "cam_rot" }
    val rotatedCam = FloatingOverlayStateHolder.cameras.value.first { it.id == "cam_rot" }
    assertEquals(322.5f, rotatedWin.rotationDegrees, 0.01f)
    assertEquals(322.5f, rotatedCam.rotationDegrees, 0.01f)

    FloatingOverlayStateHolder.closeAll()
  }

  @Test
  fun onvifPtz_buildsRealSoapRequestsAndExtractsHost() {
    val cam = CameraEntity(
      id = "cam_ptz",
      name = "PTZ Dome",
      rtspUrl = "rtsp://192.168.1.120:554/h264Preview_01_main",
      username = "admin",
      password = "ptzPassword!",
      onvifPort = 8000
    )
    assertEquals(8000, cam.onvifPort)
    assertEquals("192.168.1.120", OnvifPtzClient.extractHost(cam.rtspUrl))
    assertEquals(null, OnvifPtzClient.extractHost("android.resource://com.example/raw/sample"))
    assertEquals(
      "http://192.168.1.120:8000/onvif/ptz_service",
      OnvifPtzClient.defaultPtzUrl("192.168.1.120", cam.onvifPort)
    )

    // Pan/Tilt-only cameras (e.g. Tapo C520WS) omit unused <tt:Zoom> to avoid 400 Bad Request
    val panOnlyBody = OnvifPtzClient.buildContinuousMoveBody(
      profileToken = "profile_1",
      panX = 0.6f,
      tiltY = 0f,
      zoomX = 0f
    )
    assertTrue(panOnlyBody.contains("<tt:PanTilt"))
    assertFalse(panOnlyBody.contains("<tt:Zoom"))

    // Combined PTZ includes both axes
    val moveBody = OnvifPtzClient.buildContinuousMoveBody(
      profileToken = "Profile_1",
      panX = 0.6f,
      tiltY = -0.3f,
      zoomX = 0.8f
    )
    assertTrue(moveBody.contains("<tptz:ContinuousMove>"))
    assertTrue(moveBody.contains("<tptz:ProfileToken>Profile_1</tptz:ProfileToken>"))
    assertTrue(moveBody.contains("x=\"0.60\""))
    assertTrue(moveBody.contains("y=\"-0.30\""))
    assertTrue(moveBody.contains("<tt:Zoom"))

    val stopBody = OnvifPtzClient.buildStopBody("Profile_1")
    assertTrue(stopBody.contains("<tptz:Stop>"))
    assertTrue(stopBody.contains("<tptz:PanTilt>true</tptz:PanTilt>"))
    assertTrue(stopBody.contains("<tptz:Zoom>true</tptz:Zoom>"))

    val soap = OnvifPtzClient.buildSoapEnvelope("admin", "ptzPassword!", moveBody)
    // Regression check: XML declaration must start at byte 0 (no leading spaces -> avoids HTTP 400)
    assertTrue(soap.startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>"))
    assertFalse(soap.first().isWhitespace())
    assertTrue(soap.contains("<wsse:Username>admin</wsse:Username>"))
    assertTrue(
      soap.contains("Type=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest\"")
    )
    assertTrue(
      soap.contains("EncodingType=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary\"")
    )
    assertFalse(soap.contains("wss-wssecurity-secext-1.0.xsd#PasswordDigest"))
    assertFalse(soap.contains("wss-wssecurity-secext-1.0.xsd#Base64Binary"))
    assertTrue(soap.contains("<tptz:ContinuousMove>"))

    val textMustUnderstandSoap = OnvifPtzClient.buildSoapEnvelope(
      username = "admin",
      password = "ptzPassword!",
      bodyContent = moveBody,
      usePasswordText = true,
      includeMustUnderstand = true
    )
    assertTrue(
      textMustUnderstandSoap.contains("Type=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText\"")
    )
    assertTrue(textMustUnderstandSoap.contains("s:mustUnderstand=\"1\""))

    // Embedded RTSP credentials fallback when camera.username is empty
    val embeddedCam = CameraEntity(
      id = "tapo_cam",
      name = "C520WS",
      rtspUrl = "rtsp://tapoUser:tapoPass%21@192.168.1.148:554/stream1"
    )
    assertEquals("tapoUser" to "tapoPass!", OnvifPtzClient.resolveCredentials(embeddedCam))

    // Candidate ports always include 2020 (Tapo) and standard ONVIF ports without duplicates
    val ports = OnvifPtzClient.candidateOnvifPorts(80)
    assertEquals(80, ports.first())
    assertTrue(ports.contains(2020))
    assertEquals("/onvif/service", OnvifPtzClient.devicePathsForPort(2020).first())
    assertEquals("/onvif/device_service", OnvifPtzClient.devicePathsForPort(80).first())

    val soapFaultXml = """
      <s:Fault>
        <s:Code><s:Value>s:Sender</s:Value><s:Subcode><s:Value>ter:NotAuthorized</s:Value></s:Subcode></s:Code>
        <s:Reason><s:Text xml:lang="en">Sender not Authorized</s:Text></s:Reason>
      </s:Fault>
    """.trimIndent()
    assertEquals("Sender not Authorized", OnvifPtzClient.extractSoapFault(soapFaultXml))
    val subcodeOnlyXml = "<s:Fault><s:Code><s:Value>s:Sender</s:Value><s:Subcode><s:Value>ter:InvalidArgVal</s:Value></s:Subcode></s:Code></s:Fault>"
    assertEquals("ter:InvalidArgVal", OnvifPtzClient.extractSoapFault(subcodeOnlyXml))

    // Prefers PTZ-enabled profile when GetProfiles returns multiple profiles
    val multiProfilesXml = """
      <trt:GetProfilesResponse>
        <trt:Profiles token="snapshot_only"><tt:Name>Snap</tt:Name></trt:Profiles>
        <trt:Profiles token="profile_1"><tt:Name>Main</tt:Name><tt:PTZConfiguration token="ptz_0"/></trt:Profiles>
      </trt:GetProfilesResponse>
    """.trimIndent()
    assertEquals("profile_1", OnvifPtzClient.extractFirstProfileToken(multiProfilesXml))
    assertEquals(listOf("snapshot_only", "profile_1"), OnvifPtzClient.extractAllProfileTokens(multiProfilesXml))

    // Parses GetSystemDateAndTime UTC clock for WS-Security PasswordDigest sync
    val sysTimeXml = """
      <tds:GetSystemDateAndTimeResponse>
        <tds:SystemDateAndTime>
          <tt:UTCDateTime>
            <tt:Time><tt:Hour>12</tt:Hour><tt:Minute>30</tt:Minute><tt:Second>45</tt:Second></tt:Time>
            <tt:Date><tt:Year>2026</tt:Year><tt:Month>11</tt:Month><tt:Day>13</tt:Day></tt:Date>
          </tt:UTCDateTime>
        </tds:SystemDateAndTime>
      </tds:GetSystemDateAndTimeResponse>
    """.trimIndent()
    assertNotNull(OnvifPtzClient.parseSystemDateAndTimeUtcMs(sysTimeXml))

    // Parses GetNodes capabilities (PanTilt-only without Zoom, plus exact Continuous velocity space URI)
    val nodesXml = """
      <tptz:GetNodesResponse>
        <tptz:PTZNode token="PTZNode">
          <tt:SupportedPTZSpaces>
            <tt:ContinuousPanTiltVelocitySpace>
              <tt:URI>http://www.onvif.org/ver10/tptz/PanTiltSpaces/VelocityGenericSpace</tt:URI>
            </tt:ContinuousPanTiltVelocitySpace>
            <tt:RelativePanTiltTranslationSpace>
              <tt:URI>http://www.onvif.org/ver10/tptz/PanTiltSpaces/TranslationGenericSpace</tt:URI>
            </tt:RelativePanTiltTranslationSpace>
          </tt:SupportedPTZSpaces>
        </tptz:PTZNode>
      </tptz:GetNodesResponse>
    """.trimIndent()
    val parsedCaps = OnvifPtzClient.parseNodeCapabilities(nodesXml)
    assertTrue(parsedCaps.supportsPanTilt)
    assertFalse(parsedCaps.supportsZoom)
    assertTrue(parsedCaps.supportsContinuousMove)
    assertTrue(parsedCaps.supportsRelativeMove)
    assertEquals(
      "http://www.onvif.org/ver10/tptz/PanTiltSpaces/VelocityGenericSpace",
      parsedCaps.continuousPanTiltSpaceUri
    )

    // Parses GetPresets & builds RelativeMove fallback + HTTP Digest header
    val presetsXml = """
      <tptz:GetPresetsResponse>
        <tptz:Preset token="preset_1"><tt:Name>Gate</tt:Name></tptz:Preset>
        <tptz:Preset token="preset_2"><tt:Name>Yard</tt:Name></tptz:Preset>
      </tptz:GetPresetsResponse>
    """.trimIndent()
    val presets = OnvifPtzClient.extractPresets(presetsXml)
    assertEquals(2, presets.size)
    assertEquals("Gate", presets[0].name)

    val relBody = OnvifPtzClient.buildRelativeMoveBody("profile_1", 0.12f, -0.05f, 0f)
    assertTrue(relBody.contains("<tptz:RelativeMove>"))
    assertTrue(relBody.contains("<tt:PanTilt"))
    assertFalse(relBody.contains("<tt:Zoom"))

    val digest = OnvifPtzClient.buildDigestAuthHeader(
      wwwAuthenticate = "Digest realm=\"TP-LINK IP Camera\", nonce=\"abc123\", qop=\"auth\"",
      url = "http://192.168.1.148:2020/onvif/service",
      method = "POST",
      username = "admin",
      password = "secret"
    )
    assertNotNull(digest)
    assertTrue(digest!!.startsWith("Digest username=\"admin\""))
    assertTrue(digest.contains("uri=\"/onvif/service\""))
  }

  @Test
  fun rotationGeometry_rotates16by9To9by16WithZeroBlackSides() {
    val srcAspect = parseResolutionAspectRatio("1920x1080")
    assertEquals(16f / 9f, srcAspect, 0.001f)

    // Container flips from 16:9 to 9:16 at 90° and 270°
    assertEquals(16f / 9f, computeEffectiveContainerAspectRatio(srcAspect, 0f), 0.001f)
    assertEquals(9f / 16f, computeEffectiveContainerAspectRatio(srcAspect, 90f), 0.001f)
    assertEquals(9f / 16f, computeEffectiveContainerAspectRatio(srcAspect, 270f), 0.001f)

    // In a 9:16 frame (900x1600) rotated 90°, cover frame is 1600x900 -> rotated 900x1600 (exact 0px black sides)
    val (coverW, coverH) = computeCoverFrameSizeForRotation(
      viewportW = 900f,
      viewportH = 1600f,
      sourceAspect = srcAspect,
      rotationDegrees = 90f
    )
    assertEquals(1600f, coverW, 0.5f)
    assertEquals(900f, coverH, 0.5f)

    // In taller fullscreen portrait phone (1080x1800) rotated 90°, cover frame fills entire width & height
    val (fullW, fullH) = computeCoverFrameSizeForRotation(
      viewportW = 1080f,
      viewportH = 1800f,
      sourceAspect = srcAspect,
      rotationDegrees = 90f
    )
    assertTrue(fullH >= 1080f - 0.1f)
    assertTrue(fullW >= 1800f - 0.1f)

    // Floating window rotates footprint cleanly from 200x112.5 to 112.5x200 and preserves inverse base width
    val (floatW, floatH) = resolveFloatingWindowSizeDp(
      baseWidthDp = 200f,
      effectiveAspect = 9f / 16f,
      maxWidthDp = 340f,
      maxHeightDp = 600f
    )
    assertEquals(112.5f, floatW, 0.2f)
    assertEquals(200f, floatH, 0.2f)
    assertEquals(200f, baseWidthFromActualWidthDp(floatW, 9f / 16f), 0.2f)
  }

  @Test
  fun cameraDiscovery_parsesOnvifWsDiscoveryAndRtspStreamUri() {
    val probeXml = CameraDiscoveryEngine.buildWsDiscoveryProbeXml("1111-2222")
    assertTrue(probeXml.contains("dn:NetworkVideoTransmitter"))
    assertTrue(probeXml.contains("uuid:1111-2222"))

    val sampleResponse = """
      <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope" xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery">
        <s:Body>
          <d:ProbeMatches>
            <d:ProbeMatch>
              <d:Scopes>onvif://www.onvif.org/type/Network_Video_Transmitter onvif://www.onvif.org/name/Reolink%20Front</d:Scopes>
              <d:XAddrs>http://192.168.1.120:8000/onvif/device_service</d:XAddrs>
            </d:ProbeMatch>
          </d:ProbeMatches>
        </s:Body>
      </s:Envelope>
    """.trimIndent()

    val parsed = CameraDiscoveryEngine.parseWsDiscoveryResponse(sampleResponse, "192.168.1.120")
    assertNotNull(parsed)
    assertEquals("192.168.1.120", parsed?.ipAddress)
    assertEquals(8000, parsed?.onvifPort)
    assertEquals("Reolink", parsed?.manufacturer)
    assertEquals("rtsp://192.168.1.120:554/h264Preview_01_main", parsed?.suggestedRtspUrl)

    val streamUriXml = """
      <trt:GetStreamUriResponse xmlns:trt="http://www.onvif.org/ver10/media/wsdl" xmlns:tt="http://www.onvif.org/ver10/schema">
        <trt:MediaUri>
          <tt:Uri>rtsp://192.168.1.120:554/h264Preview_01_main?token=1&amp;ch=1</tt:Uri>
        </trt:MediaUri>
      </trt:GetStreamUriResponse>
    """.trimIndent()
    assertEquals(
      "rtsp://192.168.1.120:554/h264Preview_01_main?token=1&ch=1",
      OnvifPtzClient.extractStreamUriFromXml(streamUriXml)
    )

    val hosts = CameraDiscoveryEngine.enumerateSubnetHosts("192.168.1.42")
    assertEquals(253, hosts.size)
    assertFalse(hosts.contains("192.168.1.42"))
    assertTrue(hosts.contains("192.168.1.1"))
    assertTrue(hosts.contains("192.168.1.254"))
  }

  @Test
  fun rollingStorageRetention_calculatesCutoffAndReplacesExpiredClips() {
    val defaultCfg = CloudConfigEntity()
    assertTrue(defaultCfg.retentionEnabled)
    assertEquals(3, defaultCfg.retentionDays)
    assertEquals(0, defaultCfg.retentionHours)
    assertEquals(0, defaultCfg.retentionMinutes)
    assertEquals(3L * 24L * 60L * 60L * 1000L, defaultCfg.totalRetentionMillis())
    assertEquals("3d", defaultCfg.formatRetentionWindow())

    val customCfg = defaultCfg.copy(
      retentionDays = 1,
      retentionHours = 6,
      retentionMinutes = 30
    )
    val expectedMs = ((1L * 24L + 6L) * 60L + 30L) * 60L * 1000L
    assertEquals(expectedMs, customCfg.totalRetentionMillis())
    assertEquals("1d 6h 30m", customCfg.formatRetentionWindow())

    val disabledCfg = customCfg.copy(retentionEnabled = false)
    assertEquals(0L, disabledCfg.totalRetentionMillis())

    val now = 1_800_000_000_000L
    val threeDaysCutoff = StorageRetentionEngine.computeCutoffTimestamp(
      nowMillis = now,
      days = 3,
      hours = 0,
      minutes = 0
    )!!
    assertEquals(now - 3L * 86_400_000L, threeDaysCutoff)

    val fourDaysAgo = now - 4L * 86_400_000L
    val threeDaysAndOneSecAgo = now - (3L * 86_400_000L + 1_000L)
    val twoDaysAgo = now - 2L * 86_400_000L
    val fiveMinutesAgo = now - 5L * 60_000L

    val retained = StorageRetentionEngine.filterRetainedTimestamps(
      timestamps = listOf(fourDaysAgo, threeDaysAndOneSecAgo, twoDaysAgo, fiveMinutesAgo),
      cutoffTimestamp = threeDaysCutoff
    )
    assertEquals(listOf(twoDaysAgo, fiveMinutesAgo), retained)
  }

  @Test
  fun appLocaleManager_normalizesAndResolvesLanguagesCorrectly() {
    assertEquals(AppLocaleManager.LANG_TURKISH, AppLocaleManager.normalizeTag("tr"))
    assertEquals(AppLocaleManager.LANG_TURKISH, AppLocaleManager.normalizeTag("TR-tr"))
    assertEquals(AppLocaleManager.LANG_ENGLISH, AppLocaleManager.normalizeTag("en"))
    assertEquals(AppLocaleManager.LANG_ENGLISH, AppLocaleManager.normalizeTag("en-US"))
    assertEquals(AppLocaleManager.LANG_SYSTEM, AppLocaleManager.normalizeTag("system"))
    assertEquals(AppLocaleManager.LANG_SYSTEM, AppLocaleManager.normalizeTag("fr"))

    assertEquals("tr", AppLocaleManager.resolveEffectiveLanguage("system", "tr"))
    assertEquals("tr", AppLocaleManager.resolveEffectiveLanguage("system", "tr-TR"))
    assertEquals("en", AppLocaleManager.resolveEffectiveLanguage("system", "en"))
    assertEquals("en", AppLocaleManager.resolveEffectiveLanguage("system", "de"))
    assertEquals("tr", AppLocaleManager.resolveEffectiveLanguage("tr", "en"))
    assertEquals("en", AppLocaleManager.resolveEffectiveLanguage("en", "tr"))
  }

  @Test
  fun resilientChunking_calculatesUserDefinedIntervalsSafely() {
    val defaultCfg = CloudConfigEntity()
    assertEquals(0, defaultCfg.chunkDurationHours)
    assertEquals(5, defaultCfg.chunkDurationMinutes)
    assertTrue(defaultCfg.keepAppAlive)
    assertEquals(5L * 60L * 1000L, defaultCfg.totalChunkMillis())
    assertEquals("5m", defaultCfg.formatChunkWindow())

    val oneHourCfg = defaultCfg.copy(chunkDurationHours = 1, chunkDurationMinutes = 0)
    assertEquals(60L * 60L * 1000L, oneHourCfg.totalChunkMillis())
    assertEquals("1h", oneHourCfg.formatChunkWindow())

    val threeHoursCfg = defaultCfg.copy(chunkDurationHours = 3, chunkDurationMinutes = 0)
    assertEquals(3L * 60L * 60L * 1000L, threeHoursCfg.totalChunkMillis())
    assertEquals("3h", threeHoursCfg.formatChunkWindow())

    val mixedCfg = defaultCfg.copy(chunkDurationHours = 1, chunkDurationMinutes = 30)
    assertEquals(90L * 60L * 1000L, mixedCfg.totalChunkMillis())
    assertEquals("1h 30m", mixedCfg.formatChunkWindow())

    // Zero minutes safely clamps to minimum 1 minute so segments are always valid
    val zeroClamped = defaultCfg.copy(chunkDurationHours = 0, chunkDurationMinutes = 0)
    assertEquals(60_000L, zeroClamped.totalChunkMillis())
    assertEquals("1m", zeroClamped.formatChunkWindow())

    // Exceeding 24h safely clamps to 24h
    val maxClamped = defaultCfg.copy(chunkDurationHours = 48, chunkDurationMinutes = 30)
    assertEquals(24L * 60L * 60L * 1000L, maxClamped.totalChunkMillis())
    assertEquals("24h", maxClamped.formatChunkWindow())
  }

  @Test
  fun rtspWatchdog_sanitizesEndOfSourceBufferAndDetectsFrozenFrames() {
    // Regression check for screenshot telemetry bug: 9223372036821781ms at ~33s TIME_END_OF_SOURCE
    assertEquals(0L, RtspStreamManager.sanitizeBufferedLatencyMs(9_223_372_036_821_781L))
    assertEquals(0L, RtspStreamManager.sanitizeBufferedLatencyMs(-500L))
    assertEquals(420L, RtspStreamManager.sanitizeBufferedLatencyMs(420L))

    assertTrue(RtspStreamManager.isAbnormalBufferSentinel(9_223_372_036_821_781L, isLiveRtsp = true))
    assertFalse(RtspStreamManager.isAbnormalBufferSentinel(850L, isLiveRtsp = true))
    assertFalse(RtspStreamManager.isAbnormalBufferSentinel(9_223_372_036_821_781L, isLiveRtsp = false))

    // Normal advancing rendered frames keep stream LIVE with zero stall increment
    val healthy = RtspStreamManager.evaluateLiveVideoHealth(
      isLiveRtsp = true,
      isPlaying = true,
      playbackState = Player.STATE_READY,
      hasError = false,
      hasSelectedVideoTrack = true,
      rawBufferedMs = 320L,
      currentRenderedFrames = 900,
      previousRenderedFrames = 870,
      currentPositionMs = 30_000L,
      previousPositionMs = 29_000L
    )
    assertTrue(healthy.healthyProgress)
    assertEquals(0, healthy.stallIncrement)
    assertTrue(healthy.isLive)
    assertFalse(healthy.isReconnecting)

    // Frozen video frames (renderedOutputBufferCount stops increasing) while isPlaying stays true
    val frozenFrames = RtspStreamManager.evaluateLiveVideoHealth(
      isLiveRtsp = true,
      isPlaying = true,
      playbackState = Player.STATE_READY,
      hasError = false,
      hasSelectedVideoTrack = true,
      rawBufferedMs = 200L,
      currentRenderedFrames = 990,
      previousRenderedFrames = 990,
      currentPositionMs = 33_000L,
      previousPositionMs = 33_000L
    )
    assertFalse(frozenFrames.healthyProgress)
    assertEquals(1, frozenFrames.stallIncrement)
    assertFalse(frozenFrames.isLive)

    // TIME_END_OF_SOURCE buffer overflow while isPlaying=true triggers immediate fast reconnect weight
    val eosOverflow = RtspStreamManager.evaluateLiveVideoHealth(
      isLiveRtsp = true,
      isPlaying = true,
      playbackState = Player.STATE_READY,
      hasError = false,
      hasSelectedVideoTrack = false,
      rawBufferedMs = 9_223_372_036_821_781L,
      currentRenderedFrames = 990,
      previousRenderedFrames = 990,
      currentPositionMs = 32_994L,
      previousPositionMs = 32_994L
    )
    assertFalse(eosOverflow.healthyProgress)
    assertEquals(3, eosOverflow.stallIncrement)
    assertFalse(eosOverflow.isLive)
    assertTrue(eosOverflow.isReconnecting)

    // Live RTSP reaching STATE_ENDED is treated as dead stream needing immediate reconnect
    val rtspEnded = RtspStreamManager.evaluateLiveVideoHealth(
      isLiveRtsp = true,
      isPlaying = false,
      playbackState = Player.STATE_ENDED,
      hasError = false,
      hasSelectedVideoTrack = false,
      rawBufferedMs = 0L,
      currentRenderedFrames = 990,
      previousRenderedFrames = 990,
      currentPositionMs = 33_000L,
      previousPositionMs = 32_994L
    )
    assertFalse(rtspEnded.healthyProgress)
    assertEquals(3, rtspEnded.stallIncrement)
    assertTrue(rtspEnded.isReconnecting)

    // Startup grace prevents aggressive reconnect loops during initial RTSP handshake & first keyframe wait
    assertTrue(
      RtspStreamManager.isWithinStartupGrace(
        hasRenderedFrame = false,
        elapsedSincePrepareMs = 5_000L,
        hasError = false,
        playbackState = Player.STATE_BUFFERING
      )
    )
    assertFalse(
      RtspStreamManager.isWithinStartupGrace(
        hasRenderedFrame = false,
        elapsedSincePrepareMs = 15_000L,
        hasError = false,
        playbackState = Player.STATE_BUFFERING
      )
    )
    assertFalse(
      RtspStreamManager.isWithinStartupGrace(
        hasRenderedFrame = true,
        elapsedSincePrepareMs = 3_000L,
        hasError = false,
        playbackState = Player.STATE_READY
      )
    )
    assertFalse(
      RtspStreamManager.isWithinStartupGrace(
        hasRenderedFrame = false,
        elapsedSincePrepareMs = 3_000L,
        hasError = false,
        playbackState = Player.STATE_ENDED
      )
    )

    // When offscreen (e.g. on Alerts/Storage tab with no attached TextureView), advancing timeline stays healthy
    val offscreenAdvancing = RtspStreamManager.evaluateLiveVideoHealth(
      isLiveRtsp = true,
      isPlaying = true,
      playbackState = Player.STATE_READY,
      hasError = false,
      hasSelectedVideoTrack = true,
      rawBufferedMs = 250L,
      currentRenderedFrames = 990,
      previousRenderedFrames = 990,
      currentPositionMs = 42_000L,
      previousPositionMs = 41_000L,
      hasAttachedSurface = false
    )
    assertTrue(offscreenAdvancing.healthyProgress)
    assertEquals(0, offscreenAdvancing.stallIncrement)
  }

  @Test
  fun deviceStorageExporter_rejectsIncompleteClipsAndAcceptsPlayableClips() {
    val tempFile = java.io.File.createTempFile("test_clip_validation", ".mp4")
    try {
      tempFile.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
      assertEquals(5L, tempFile.length())
      var rejected = false
      try {
        DeviceStorageExporter.requireValidClipFile(tempFile)
      } catch (_: IllegalStateException) {
        rejected = true
      }
      assertTrue("Incomplete 5-byte clip must be rejected rather than stubbed", rejected)

      // Valid >256-byte media payload passes validation cleanly
      tempFile.writeBytes(ByteArray(512) { 0x2A })
      DeviceStorageExporter.requireValidClipFile(tempFile)
      assertTrue(StorageTimelineEngine.isPlayableClipFile(tempFile))
    } finally {
      tempFile.delete()
    }
  }

  @Test
  fun storageTimelineEngine_buildsChronologicalChunksAndResolvesScrubTargets() {
    val baseTime = 1_760_000_000_000L
    // Out-of-order DB list to verify chronological ascending stitching
    val clips = listOf(
      RecordedClipEntity(
        id = "chunk_3_gap",
        cameraId = "cam_a",
        cameraName = "Tapo C520WS",
        timestamp = baseTime + 660_000L, // 60s gap after chunk_2 ended
        durationSeconds = 300,
        fileSizeMb = 12.4f,
        triggerType = ClipTriggerType.MOTION_ALERT,
        filePath = "/tmp/chunk_3.mp4"
      ),
      RecordedClipEntity(
        id = "chunk_2",
        cameraId = "cam_a",
        cameraName = "Tapo C520WS",
        timestamp = baseTime + 300_000L, // starts cleanly right as chunk_1 (300s) ends
        durationSeconds = 300,
        fileSizeMb = 11.8f,
        triggerType = ClipTriggerType.SCHEDULED,
        filePath = "/tmp/chunk_2.mp4"
      ),
      RecordedClipEntity(
        id = "chunk_other_cam",
        cameraId = "cam_b",
        cameraName = "Garage RTSP",
        timestamp = baseTime + 100_000L,
        durationSeconds = 120,
        fileSizeMb = 5.1f,
        triggerType = ClipTriggerType.MANUAL,
        filePath = "/tmp/chunk_b.mp4"
      ),
      RecordedClipEntity(
        id = "chunk_1",
        cameraId = "cam_a",
        cameraName = "Tapo C520WS",
        timestamp = baseTime,
        durationSeconds = 300,
        fileSizeMb = 12.0f,
        triggerType = ClipTriggerType.SCHEDULED,
        filePath = "/tmp/chunk_1.mp4"
      )
    )

    val camATimeline = StorageTimelineEngine.buildTimeline(
      clips = clips,
      cameraIdFilter = "cam_a",
      requirePlayable = false
    )
    assertEquals(3, camATimeline.segments.size)
    assertEquals("chunk_1", camATimeline.segments[0].clip.id)
    assertEquals("chunk_2", camATimeline.segments[1].clip.id)
    assertEquals("chunk_3_gap", camATimeline.segments[2].clip.id)

    // Contiguous chunk_1 -> chunk_2 has 0ms gap, chunk_2 -> chunk_3 has 60s gap
    assertEquals(0L, camATimeline.segments[1].gapBeforeMs)
    assertEquals(60_000L, camATimeline.segments[2].gapBeforeMs)
    assertEquals(900_000L, camATimeline.totalFootageMs)

    // Scrubbing to 50% (450s of 900s) lands inside chunk_2 at 150s
    val midTarget = StorageTimelineEngine.resolveSeekTarget(camATimeline, 0.5f)!!
    assertEquals(1, midTarget.segmentIndex)
    assertEquals(150_000L, midTarget.positionInClipMs)

    // Overall progress inverse maps back cleanly to 0.5
    val progress = StorageTimelineEngine.computeOverallProgress(
      timeline = camATimeline,
      currentIndex = midTarget.segmentIndex,
      positionInClipMs = midTarget.positionInClipMs
    )
    assertEquals(0.5f, progress, 0.001f)

    // Wall-clock time reflects chunk_2 start + 150s
    assertEquals(
      baseTime + 450_000L,
      StorageTimelineEngine.resolveWallClockAt(camATimeline.segments[1], 150_000L)
    )
    assertEquals("05:00", StorageTimelineEngine.formatDurationHms(300_000L))
    assertEquals("1:05:00", StorageTimelineEngine.formatDurationHms(3_900_000L))
  }

  @Test
  fun remoteHubServer_tailscaleIpv4AndInterfaceClassification() {
    // Valid Tailscale CGNAT 100.64.0.0/10 addresses (second octet 64..127)
    assertTrue(RemoteHubServer.isTailscaleIpv4("100.64.0.1"))
    assertTrue(RemoteHubServer.isTailscaleIpv4("100.101.42.19"))
    assertTrue(RemoteHubServer.isTailscaleIpv4("100.127.255.254"))

    // Outside 100.64.0.0/10
    assertFalse(RemoteHubServer.isTailscaleIpv4("100.63.255.254"))
    assertFalse(RemoteHubServer.isTailscaleIpv4("100.128.0.1"))
    assertFalse(RemoteHubServer.isTailscaleIpv4("192.168.1.40"))
    assertFalse(RemoteHubServer.isTailscaleIpv4("not-an-ip"))

    assertEquals(
      EndpointKind.TAILSCALE,
      RemoteHubServer.classifyNetworkInterface("tun0", "100.88.12.3")
    )
    assertEquals(
      EndpointKind.TAILSCALE,
      RemoteHubServer.classifyNetworkInterface("tailscale0", "100.100.100.100")
    )
    assertEquals(
      EndpointKind.WIREGUARD,
      RemoteHubServer.classifyNetworkInterface("wg0", "10.66.66.2")
    )
    assertEquals(
      EndpointKind.ZEROTIER,
      RemoteHubServer.classifyNetworkInterface("zt0", "10.147.20.5")
    )
    assertEquals(
      EndpointKind.VPN_TUNNEL,
      RemoteHubServer.classifyNetworkInterface("tun1", "10.8.0.6")
    )
    assertEquals(
      EndpointKind.WIFI_LAN,
      RemoteHubServer.classifyNetworkInterface("wlan0", "192.168.1.50")
    )
    assertEquals(
      EndpointKind.HOTSPOT_USB,
      RemoteHubServer.classifyNetworkInterface("swlan0", "192.168.43.1")
    )
    assertEquals(
      EndpointKind.HOTSPOT_USB,
      RemoteHubServer.classifyNetworkInterface("rndis0", "192.168.42.129")
    )
    assertEquals(
      EndpointKind.OTHER,
      RemoteHubServer.classifyNetworkInterface("rmnet_data0", "172.20.1.5")
    )

    // Access scope enforcement
    val endpoints = listOf(
      NetworkEndpoint("tailscale0", "100.88.12.1", EndpointKind.TAILSCALE, "http://100.88.12.1:8088"),
      NetworkEndpoint("wg0", "10.66.66.1", EndpointKind.WIREGUARD, "http://10.66.66.1:8088"),
      NetworkEndpoint("wlan0", "192.168.1.10", EndpointKind.WIFI_LAN, "http://192.168.1.10:8088")
    )
    assertTrue(RemoteHubServer.isClientAllowedByScope("127.0.0.1", "127.0.0.1", HubAccessScope.VPN_ONLY, endpoints))
    assertTrue(RemoteHubServer.isClientAllowedByScope("100.88.12.3", "100.88.12.1", HubAccessScope.VPN_ONLY, endpoints))
    assertTrue(RemoteHubServer.isClientAllowedByScope("10.66.66.9", "10.66.66.1", HubAccessScope.VPN_ONLY, endpoints))
    assertFalse(RemoteHubServer.isClientAllowedByScope("192.168.1.40", "192.168.1.10", HubAccessScope.VPN_ONLY, endpoints))
    assertTrue(RemoteHubServer.isClientAllowedByScope("192.168.1.40", "192.168.1.10", HubAccessScope.LAN_AND_VPN, endpoints))
    assertFalse(RemoteHubServer.isClientAllowedByScope("8.8.8.8", "172.20.1.5", HubAccessScope.LAN_AND_VPN, endpoints))
  }

  @Test
  fun remoteHubServer_httpRangeParsing_handlesBoundsAndSuffixes() {
    val total = 1000L

    val firstHalf = RemoteHubServer.parseHttpRange("bytes=0-499", total)!!
    assertEquals(0L, firstHalf.start)
    assertEquals(499L, firstHalf.end)
    assertEquals(500L, firstHalf.contentLength)

    val openEnd = RemoteHubServer.parseHttpRange("bytes=750-", total)!!
    assertEquals(750L, openEnd.start)
    assertEquals(999L, openEnd.end)
    assertEquals(250L, openEnd.contentLength)

    val clampedEnd = RemoteHubServer.parseHttpRange("bytes=900-5000", total)!!
    assertEquals(900L, clampedEnd.start)
    assertEquals(999L, clampedEnd.end)
    assertEquals(100L, clampedEnd.contentLength)

    val suffix = RemoteHubServer.parseHttpRange("bytes=-128", total)!!
    assertEquals(872L, suffix.start)
    assertEquals(999L, suffix.end)
    assertEquals(128L, suffix.contentLength)

    // Invalid ranges return null (triggers 416)
    assertNull(RemoteHubServer.parseHttpRange("bytes=1000-1100", total))
    assertNull(RemoteHubServer.parseHttpRange("bytes=500-200", total))
    assertNull(RemoteHubServer.parseHttpRange("items=0-10", total))
  }

  @Test
  fun remoteHubServer_pbkdf2PasswordAndStrength_verifyCorrectly() {
    assertEquals(PasswordStrength.WEAK, RemoteHubServer.evaluatePasswordStrength("abc123"))
    assertEquals(PasswordStrength.FAIR, RemoteHubServer.evaluatePasswordStrength("CamWatch9"))
    assertEquals(PasswordStrength.STRONG, RemoteHubServer.evaluatePasswordStrength("OmniView!2026Hub"))

    val (saltHex, hashHex) = RemoteHubServer.hashPassword("OmniView!2026Hub", iterations = 2_000)
    assertEquals(32, saltHex.length)
    assertEquals(64, hashHex.length)
    assertTrue(RemoteHubServer.verifyPassword("OmniView!2026Hub", saltHex, hashHex, iterations = 2_000))
    assertFalse(RemoteHubServer.verifyPassword("WrongPass!", saltHex, hashHex, iterations = 2_000))
  }

  @Test
  fun remoteHubServer_liveSocketAuthPtzAndRangeStreaming() {
    val tempClip = File.createTempFile("hub_test_clip", ".mp4").apply {
      deleteOnExit()
      writeBytes("0123456789ABCDEF".toByteArray())
    }
    var lastPtzCall: String? = null

    val testBackend = object : RemoteHubBackend {
      override fun getSystemHealth() = HubSystemHealth("SparePixel4", batteryPercent = 96, isPluggedIn = true, freeStorageMb = 8192L)
      override fun getCameras() = listOf(
        HubCameraSnapshot(
          id = "cam_1",
          name = "Porch \"Main\"",
          location = "Front",
          onvifPort = 2020,
          rotationDegrees = 0f,
          isMotionDetectionEnabled = true,
          isLive = true,
          isReconnecting = false,
          fps = 25,
          bitrateKbps = 2048,
          resolution = "1920x1080",
          codec = "H264",
          isRecording = false
        )
      )
      override fun getClips(cameraId: String?) = listOf(
        HubClipSnapshot("clip_1", "cam_1", "Porch", 1731333600000L, 15, 4.5f, "MANUAL", tempClip.absolutePath)
      )
      override fun getClipFile(clipId: String) = if (clipId == "clip_1") tempClip else null
      override fun getAlerts(limit: Int) = emptyList<HubAlertSnapshot>()
      override fun captureCameraJpeg(cameraId: String) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
      override fun performPtz(cameraId: String, action: String, pan: Float, tilt: Float, zoom: Float, presetToken: String): Pair<Boolean, String> {
        lastPtzCall = "$cameraId:$action:$pan"
        return true to "Moved"
      }
      override fun startRecording(cameraId: String) = true
      override fun stopRecording(cameraId: String) = true
      override fun triggerSnapshot(cameraId: String) = true
    }

    val server = RemoteHubServer(testBackend)
    val username = "hubadmin"
    val password = "StrongHub#Password99"
    val apiKey = RemoteHubServer.generateApiKey()
    val apiKeyHash = RemoteHubServer.sha256Hex(apiKey)
    val http = OkHttpClient()

    try {
      server.startWithPassword(
        port = 0,
        username = username,
        password = password,
        iterations = 1_500,
        allowRemoteControl = true
      )
      val port = server.listeningPort
      assertTrue(port > 0)
      assertTrue(server.state.value.isRunning)

      // 1. Public /health works without credentials
      http.newCall(Request.Builder().url("http://127.0.0.1:$port/health").build()).execute().use { resp ->
        assertEquals(200, resp.code)
        val body = resp.body!!.string()
        assertTrue(body.contains("\"status\":\"ok\""))
      }

      // 2. Protected /api/cameras rejects unauthenticated requests
      http.newCall(Request.Builder().url("http://127.0.0.1:$port/api/cameras").build()).execute().use { resp ->
        assertEquals(401, resp.code)
      }

      // 3. HTTP Basic authentication succeeds & escapes quotes cleanly
      val basicCreds = Base64.getEncoder().encodeToString("$username:$password".toByteArray(StandardCharsets.UTF_8))
      http.newCall(
        Request.Builder()
          .url("http://127.0.0.1:$port/api/cameras")
          .addHeader("Authorization", "Basic $basicCreds")
          .build()
      ).execute().use { resp ->
        assertEquals(200, resp.code)
        val body = resp.body!!.string()
        assertTrue(body.contains("Porch \\\"Main\\\""))
        assertTrue(body.contains("\"fps\":25"))
      }

      // 4. Wrong password fails login; correct username+password issues HttpOnly session cookie
      val badLogin = """{"username":"$username","password":"wrong"}""".toRequestBody("application/json".toMediaType())
      http.newCall(Request.Builder().url("http://127.0.0.1:$port/api/login").post(badLogin).build()).execute().use { resp ->
        assertEquals(401, resp.code)
      }

      val goodLogin = """{"username":"$username","password":"$password"}""".toRequestBody("application/json".toMediaType())
      var sessionCookie = ""
      http.newCall(Request.Builder().url("http://127.0.0.1:$port/api/login").post(goodLogin).build()).execute().use { resp ->
        assertEquals(200, resp.code)
        val setCookie = resp.header("Set-Cookie") ?: ""
        assertTrue(setCookie.contains("omniview_hub_session="))
        assertTrue(setCookie.contains("HttpOnly"))
        sessionCookie = setCookie.substringBefore(";")
      }

      http.newCall(
        Request.Builder()
          .url("http://127.0.0.1:$port/")
          .addHeader("Cookie", sessionCookie)
          .build()
      ).execute().use { resp ->
        assertEquals(200, resp.code)
        val html = resp.body!!.string()
        assertTrue(html.contains("OmniView Remote Hub"))
      }

      // 5. HTTP 206 Partial Content byte-range streaming for /api/clips/{id}/stream
      http.newCall(
        Request.Builder()
          .url("http://127.0.0.1:$port/api/clips/clip_1/stream")
          .addHeader("Cookie", sessionCookie)
          .addHeader("Range", "bytes=2-5")
          .build()
      ).execute().use { resp ->
        assertEquals(206, resp.code)
        assertEquals("bytes 2-5/16", resp.header("Content-Range"))
        assertEquals("2345", resp.body!!.string())
      }

      // 6. Session revocation invalidates active browser session cookie
      server.revokeAllSessions()
      http.newCall(
        Request.Builder()
          .url("http://127.0.0.1:$port/api/cameras")
          .addHeader("Cookie", sessionCookie)
          .build()
      ).execute().use { resp ->
        assertEquals(401, resp.code)
      }

      // 7. Optional SHA-256-hashed API key works for PTZ and is blocked when allowRemoteControl=false
      val curState = server.state.value
      server.configure(
        enabled = true,
        port = port,
        username = curState.username,
        passwordSaltHex = curState.passwordSaltHex,
        passwordHashHex = curState.passwordHashHex,
        passwordIterations = curState.passwordIterations,
        apiKeyEnabled = true,
        apiKeySha256Hex = apiKeyHash,
        allowRemoteControl = true
      )

      val ptzPayload = """{"action":"move","pan":0.5,"tilt":0,"zoom":0}""".toRequestBody("application/json".toMediaType())
      http.newCall(
        Request.Builder()
          .url("http://127.0.0.1:$port/api/cameras/cam_1/ptz")
          .addHeader("X-Hub-Token", apiKey)
          .post(ptzPayload)
          .build()
      ).execute().use { resp ->
        assertEquals(200, resp.code)
        assertEquals("cam_1:move:0.5", lastPtzCall)
      }

      server.configure(
        enabled = true,
        port = port,
        username = curState.username,
        passwordSaltHex = curState.passwordSaltHex,
        passwordHashHex = curState.passwordHashHex,
        passwordIterations = curState.passwordIterations,
        apiKeyEnabled = true,
        apiKeySha256Hex = apiKeyHash,
        allowRemoteControl = false
      )
      val ptzBlockedPayload = """{"action":"move","pan":0.5,"tilt":0,"zoom":0}""".toRequestBody("application/json".toMediaType())
      http.newCall(
        Request.Builder()
          .url("http://127.0.0.1:$port/api/cameras/cam_1/ptz")
          .addHeader("X-Hub-Token", apiKey)
          .post(ptzBlockedPayload)
          .build()
      ).execute().use { resp ->
        assertEquals(403, resp.code)
      }
    } finally {
      server.release()
    }
  }

  @Test
  fun remoteStorageProtocol_smb2NegotiateAndFtpPasvAndFolderLayouts() {
    // 1. Folder layout builder
    val ts = 1_760_000_000_000L
    assertEquals(
      "clip.mp4",
      RemoteStorageProtocolClient.buildRemoteRelativePath(RemoteFolderLayout.FLAT, "Front Gate", ts, "clip.mp4")
    )
    assertEquals(
      "Front_Gate/clip.mp4",
      RemoteStorageProtocolClient.buildRemoteRelativePath(RemoteFolderLayout.BY_CAMERA, "Front Gate", ts, "clip.mp4")
    )
    val byDate = RemoteStorageProtocolClient.buildRemoteRelativePath(RemoteFolderLayout.BY_CAMERA_AND_DATE, "Front Gate", ts, "clip.mp4")
    assertTrue(byDate.startsWith("Front_Gate/") && byDate.endsWith("/clip.mp4") && byDate.split("/").size == 3)

    // 2. SMB2 Negotiate request packet & response parser
    val negReq = RemoteStorageProtocolClient.buildSmb2NegotiatePacket()
    assertEquals(0xFE.toByte(), negReq[4])
    assertEquals('S'.code.toByte(), negReq[5])
    assertEquals('M'.code.toByte(), negReq[6])
    assertEquals('B'.code.toByte(), negReq[7])

    // Valid SMB 3.1.1 Negotiate Response (4-byte NetBIOS + 64-byte SMB2 header + 8-byte body)
    val smbRespPacket = ByteArray(4 + 64 + 8)
    val smbLen = 64 + 8
    smbRespPacket[1] = ((smbLen ushr 16) and 0xFF).toByte()
    smbRespPacket[2] = ((smbLen ushr 8) and 0xFF).toByte()
    smbRespPacket[3] = (smbLen and 0xFF).toByte()
    smbRespPacket[4] = 0xFE.toByte()
    smbRespPacket[5] = 'S'.code.toByte()
    smbRespPacket[6] = 'M'.code.toByte()
    smbRespPacket[7] = 'B'.code.toByte()
    smbRespPacket[4 + 64 + 2] = 0x03 // signing enabled + required
    smbRespPacket[4 + 64 + 4] = 0x11 // 0x0311 -> SMB 3.1.1
    smbRespPacket[4 + 64 + 5] = 0x03

    val parsed = RemoteStorageProtocolClient.parseSmb2NegotiateResponse(smbRespPacket)!!
    assertTrue(parsed.isSmb2)
    assertEquals(0x0311, parsed.dialectCode)
    assertEquals("SMB 3.1.1", parsed.dialectLabel)
    assertTrue(parsed.signingEnabled)
    assertTrue(parsed.signingRequired)

    // 3. Loopback socket SMB2 dialect probe + validation checks
    val smbServer = ServerSocket(0)
    val smbThread = Thread {
      smbServer.accept().use { s ->
        s.getInputStream().read(ByteArray(256))
        s.getOutputStream().write(smbRespPacket)
        s.getOutputStream().flush()
      }
    }
    smbThread.start()
    try {
      val probed = RemoteStorageProtocolClient.probeSmb2Negotiate("127.0.0.1", smbServer.localPort)!!
      assertTrue(probed.isSmb2)
      assertEquals("SMB 3.1.1", probed.dialectLabel)

      val missingHostRes = runBlocking {
        RemoteStorageProtocolClient.testSmbConnection(
          context = null,
          host = "",
          port = 445,
          share = "cctv",
          subfolder = "OmniView",
          workgroup = "WORKGROUP",
          username = "nasuser",
          password = "secret",
          safTreeUri = ""
        )
      }
      assertFalse(missingHostRes.success)
    } finally {
      smbServer.close()
      smbThread.join(2000)
    }

    // 4. FTP PASV parser & loopback FTP handshake test
    val pasv = RemoteStorageProtocolClient.parsePasvEndpoint("227 Entering Passive Mode (192,168,1,50,195,80).", "10.0.0.2")
    assertEquals("192.168.1.50" to (195 * 256 + 80), pasv)

    val ftpServer = ServerSocket(0)
    val ftpThread = Thread {
      ftpServer.accept().use { s ->
        val out = s.getOutputStream()
        val reader = s.getInputStream().bufferedReader()
        out.write("220 OmniView Test FTP Ready\r\n".toByteArray())
        out.flush()
        reader.readLine() // USER
        out.write("331 Password required\r\n".toByteArray())
        out.flush()
        reader.readLine() // PASS
        out.write("230 User logged in\r\n".toByteArray())
        out.flush()
        reader.readLine() // PWD
        out.write("257 \"/OmniView\" is current directory\r\n".toByteArray())
        out.flush()
      }
    }
    ftpThread.start()
    try {
      val ftpRes = runBlocking {
        RemoteStorageProtocolClient.testFtpConnection(
          host = "127.0.0.1",
          port = ftpServer.localPort,
          username = "admin",
          password = "pw"
        )
      }
      assertTrue(ftpRes.success)
      assertTrue(ftpRes.details.contains("/OmniView"))
    } finally {
      ftpServer.close()
      ftpThread.join(2000)
    }
  }

  @Test
  fun storageTimelineEngine_filtersStubsAndRemoteHubMediaTokens() {
    val tempDir = createTempDir("omniview_stubs")
    tempDir.deleteOnExit()

    val stubFile = File(tempDir, "stub.mp4").apply {
      writeBytes(ByteArray(32)) // 32 bytes <= 256 bytes stub threshold
    }
    val validFile = File(tempDir, "valid.mp4").apply {
      writeBytes(ByteArray(512)) // 512 bytes > 256 bytes playable
    }

    val clipStub = RecordedClipEntity(
      id = "clip_stub",
      cameraId = "cam_1",
      cameraName = "Test Cam",
      timestamp = System.currentTimeMillis(),
      durationSeconds = 60,
      fileSizeMb = 0.1f,
      triggerType = ClipTriggerType.MOTION_ALERT,
      filePath = stubFile.absolutePath
    )
    val clipValid = RecordedClipEntity(
      id = "clip_valid",
      cameraId = "cam_1",
      cameraName = "Test Cam",
      timestamp = System.currentTimeMillis() + 60_000L,
      durationSeconds = 60,
      fileSizeMb = 0.5f,
      triggerType = ClipTriggerType.MOTION_ALERT,
      filePath = validFile.absolutePath
    )

    // With requirePlayable=true, timeline engine filters out <=256 byte stub files
    val timeline = StorageTimelineEngine.buildTimeline(
      clips = listOf(clipStub, clipValid),
      cameraIdFilter = "cam_1",
      context = null,
      requirePlayable = true
    )
    assertEquals(1, timeline.segments.size)
    assertEquals("clip_valid", timeline.segments[0].clip.id)

    // Test RemoteHubServer scoped media token access
    val backend = object : RemoteHubBackend {
      override fun getSystemHealth() = HubSystemHealth()
      override fun getCameras() = emptyList<HubCameraSnapshot>()
      override fun getClips(cameraId: String?) = emptyList<HubClipSnapshot>()
      override fun getClipFile(clipId: String) = null
      override fun getAlerts(limit: Int) = emptyList<HubAlertSnapshot>()
      override fun captureCameraJpeg(cameraId: String) = byteArrayOf(1, 2, 3, 4)
      override fun performPtz(cameraId: String, action: String, pan: Float, tilt: Float, zoom: Float, presetToken: String) = true to "OK"
      override fun startRecording(cameraId: String) = true
      override fun stopRecording(cameraId: String) = true
      override fun triggerSnapshot(cameraId: String) = true
    }

    val server = RemoteHubServer(backend)
    val http = OkHttpClient()
    try {
      server.startWithPassword(port = 0, username = "admin", password = "SecretPassword123!")
      val port = server.listeningPort
      assertTrue(port > 0)

      // Unauthenticated frame request without token fails (401)
      http.newCall(Request.Builder().url("http://127.0.0.1:$port/api/cameras/cam_1/frame.jpg").build()).execute().use { resp ->
        assertEquals(401, resp.code)
      }
    } finally {
      server.stop()
      runCatching { tempDir.deleteRecursively() }
    }
  }

  @Test
  fun cameraStreamRecorder_yuv420BufferRespectsStrideAndSliceHeightPadding() {
    val width = 4
    val height = 4
    val stride = 8
    val sliceHeight = 6
    val pureRed = 0xFFFF0000.toInt()
    val pureBlue = 0xFF0000FF.toInt()
    val argb = IntArray(width * height) { idx ->
      val row = idx / width
      if (row < 2) pureRed else pureBlue
    }

    // 1. Planar YUV420 (I420): Y = stride * sliceHeight (48), U = (stride/2) * (sliceHeight/2) (12), V = 12
    val planarSize = stride * sliceHeight + 2 * (stride / 2) * (sliceHeight / 2)
    val planarBuf = ByteBuffer.allocateDirect(planarSize)
    val writtenPlanar = CameraStreamRecorder.writeArgbToYuv420Buffer(
      argb = argb,
      width = width,
      height = height,
      stride = stride,
      sliceHeight = sliceHeight,
      output = planarBuf,
      isPlanar = true
    )
    assertEquals(planarSize, writtenPlanar)
    val planarBytes = ByteArray(planarSize)
    planarBuf.get(planarBytes)
    // Top row pixels sit at offsets 0..3; padding bytes 4..7 remain zeroed, row 2 starts at offset 2 * stride
    val expectedRedY = (((66 * 255 + 128) shr 8) + 16).toByte()
    val expectedBlueY = (((25 * 255 + 128) shr 8) + 16).toByte()
    assertEquals(expectedRedY, planarBytes[0])
    assertEquals(expectedRedY, planarBytes[stride + 3])
    assertEquals(0.toByte(), planarBytes[4]) // stride padding not corrupted
    assertEquals(expectedBlueY, planarBytes[2 * stride])
    assertEquals(expectedBlueY, planarBytes[3 * stride + 3])

    // 2. Semi-planar YUV420 (NV12): UV plane starts at stride * sliceHeight with full stride per chroma row
    val semiSize = stride * sliceHeight + stride * (sliceHeight / 2)
    val semiBuf = ByteBuffer.allocateDirect(semiSize)
    val writtenSemi = CameraStreamRecorder.writeArgbToYuv420Buffer(
      argb = argb,
      width = width,
      height = height,
      stride = stride,
      sliceHeight = sliceHeight,
      output = semiBuf,
      isPlanar = false
    )
    assertEquals(semiSize, writtenSemi)
    val semiBytes = ByteArray(semiSize)
    semiBuf.get(semiBytes)
    assertEquals(expectedRedY, semiBytes[0])
    assertEquals(expectedBlueY, semiBytes[2 * stride])
    // Red chroma has low U and high V; Blue chroma has high U and low V
    val uvBase = stride * sliceHeight
    val redU = semiBytes[uvBase].toInt() and 0xFF
    val redV = semiBytes[uvBase + 1].toInt() and 0xFF
    val blueU = semiBytes[uvBase + stride].toInt() and 0xFF
    val blueV = semiBytes[uvBase + stride + 1].toInt() and 0xFF
    assertTrue(redV > redU)
    assertTrue(blueU > blueV)
  }

  @Test
  fun remoteStorageProtocolClient_sftpValidationAndBannerProbe() {
    runBlocking {
      val missingHost = RemoteStorageProtocolClient.testSftpConnection(
        host = "",
        port = 22,
        username = "nas",
        password = "secret",
        baseDir = "/OmniView"
      )
      assertFalse(missingHost.success)
      assertTrue(missingHost.summary.contains("Missing SFTP host"))

      val missingUser = RemoteStorageProtocolClient.testSftpConnection(
        host = "192.168.1.50",
        port = 22,
        username = "",
        password = "secret",
        baseDir = "/OmniView"
      )
      assertFalse(missingUser.success)
      assertTrue(missingUser.summary.contains("Missing SFTP username"))

      val missingFile = RemoteStorageProtocolClient.uploadViaSftp(
        host = "192.168.1.50",
        port = 22,
        username = "nas",
        password = "secret",
        baseDir = "/OmniView",
        relativePath = "Front_Gate/clip.mp4",
        file = File("/nonexistent_omniview_clip.mp4")
      )
      assertTrue(missingFile.isFailure)
    }

    val sshServer = ServerSocket(0)
    val sshThread = Thread {
      runCatching {
        sshServer.accept().use { sock ->
          sock.getOutputStream().write("SSH-2.0-OpenSSH_9.6 OmniViewTest\r\n".toByteArray())
          sock.getOutputStream().flush()
        }
      }
    }
    sshThread.start()
    try {
      val bannerRes = runBlocking {
        RemoteStorageProtocolClient.testSftpBanner("127.0.0.1", sshServer.localPort)
      }
      assertTrue(bannerRes.success)
      assertTrue(bannerRes.details.contains("SSH-2.0-OpenSSH"))
    } finally {
      sshServer.close()
      sshThread.join(2000)
    }
  }

  @Test
  fun recordingScheduler_sessionTickActions_coverContinuousRotationAndRecovery() {
    val segmentMs = 5L * 60L * 1000L

    // Scheduled continuous recording stays active when alive and below chunk duration
    assertEquals(
      RecordingSchedulerEngine.SessionTickAction.KEEP_RECORDING,
      RecordingSchedulerEngine.evaluateSessionAction(
        triggerType = ClipTriggerType.SCHEDULED,
        elapsedMs = 60_000L,
        segmentDurationMs = segmentMs,
        isScheduleStillActive = true,
        isRecorderAlive = true
      )
    )

    // Scheduled continuous recording rotates seamlessly when chunk duration elapses
    assertEquals(
      RecordingSchedulerEngine.SessionTickAction.ROTATE_CHUNK,
      RecordingSchedulerEngine.evaluateSessionAction(
        triggerType = ClipTriggerType.SCHEDULED,
        elapsedMs = segmentMs,
        segmentDurationMs = segmentMs,
        isScheduleStillActive = true,
        isRecorderAlive = true
      )
    )

    // Scheduled continuous recording recovers immediately if codec died mid-chunk
    assertEquals(
      RecordingSchedulerEngine.SessionTickAction.RECOVER_DEAD_RECORDER,
      RecordingSchedulerEngine.evaluateSessionAction(
        triggerType = ClipTriggerType.SCHEDULED,
        elapsedMs = 45_000L,
        segmentDurationMs = segmentMs,
        isScheduleStillActive = true,
        isRecorderAlive = false
      )
    )

    // Scheduled recording stops cleanly once the schedule window ends
    assertEquals(
      RecordingSchedulerEngine.SessionTickAction.STOP_ENDED_SCHEDULE,
      RecordingSchedulerEngine.evaluateSessionAction(
        triggerType = ClipTriggerType.SCHEDULED,
        elapsedMs = 45_000L,
        segmentDurationMs = segmentMs,
        isScheduleStillActive = false,
        isRecorderAlive = false
      )
    )

    // Manual recording keeps going, rotates chunks, and auto-recovers even outside schedules
    assertEquals(
      RecordingSchedulerEngine.SessionTickAction.KEEP_RECORDING,
      RecordingSchedulerEngine.evaluateSessionAction(
        triggerType = ClipTriggerType.MANUAL,
        elapsedMs = 120_000L,
        segmentDurationMs = segmentMs,
        isScheduleStillActive = false,
        isRecorderAlive = true
      )
    )
    assertEquals(
      RecordingSchedulerEngine.SessionTickAction.ROTATE_CHUNK,
      RecordingSchedulerEngine.evaluateSessionAction(
        triggerType = ClipTriggerType.MANUAL,
        elapsedMs = segmentMs + 100L,
        segmentDurationMs = segmentMs,
        isScheduleStillActive = false,
        isRecorderAlive = true
      )
    )
    assertEquals(
      RecordingSchedulerEngine.SessionTickAction.RECOVER_DEAD_RECORDER,
      RecordingSchedulerEngine.evaluateSessionAction(
        triggerType = ClipTriggerType.MANUAL,
        elapsedMs = 10_000L,
        segmentDurationMs = segmentMs,
        isScheduleStillActive = false,
        isRecorderAlive = false
      )
    )
  }

  @Test
  fun recordingScheduler_backoffAndErrorEmission_preventPrematureAbort() {
    assertEquals(500L, RecordingSchedulerEngine.computeRetryBackoffMs(0))
    assertEquals(1_500L, RecordingSchedulerEngine.computeRetryBackoffMs(1))
    assertEquals(3_000L, RecordingSchedulerEngine.computeRetryBackoffMs(2))
    assertEquals(5_000L, RecordingSchedulerEngine.computeRetryBackoffMs(3))
    assertEquals(10_000L, RecordingSchedulerEngine.computeRetryBackoffMs(12))

    // If a chunk actually recorded frames before a hardware hiccup, rotate without surfacing fatal error
    assertFalse(RecordingSchedulerEngine.shouldEmitRecordingError(hadFrames = true, consecutiveFailures = 0))
    assertFalse(RecordingSchedulerEngine.shouldEmitRecordingError(hadFrames = true, consecutiveFailures = 5))
    // Single 0-frame glitch backs off silently; repeated 0-frame failures surface diagnostic error
    assertFalse(RecordingSchedulerEngine.shouldEmitRecordingError(hadFrames = false, consecutiveFailures = 1))
    assertTrue(RecordingSchedulerEngine.shouldEmitRecordingError(hadFrames = false, consecutiveFailures = 2))
  }

  @Test
  fun streamManager_surfaceRebindAndHeadlessGrabberGuards() {
    val playerOne = Any()
    val playerTwo = Any()

    assertTrue(RtspStreamManager.needsSurfaceRebind(null, playerOne))
    assertFalse(RtspStreamManager.needsSurfaceRebind(playerOne, playerOne))
    assertTrue(RtspStreamManager.needsSurfaceRebind(playerOne, playerTwo))

    // When a foreground TextureView is mounted and available, do NOT steal its surface with headless grabber
    assertFalse(
      RtspStreamManager.shouldAttachHeadlessGrabber(
        isAppInForeground = true,
        attachedSurfaceCount = 1,
        hasAvailableTextureView = true
      )
    )
    // In background or when no live TextureView is attached, attach headless grabber so recording continues
    assertTrue(
      RtspStreamManager.shouldAttachHeadlessGrabber(
        isAppInForeground = false,
        attachedSurfaceCount = 1,
        hasAvailableTextureView = true
      )
    )
    assertTrue(
      RtspStreamManager.shouldAttachHeadlessGrabber(
        isAppInForeground = true,
        attachedSurfaceCount = 0,
        hasAvailableTextureView = false
      )
    )
  }

  @Test
  fun storageRetention_excludesActiveRecordingPathsFromPruning() {
    val activePath = "/data/user/0/com.example/files/recordings/cam1_active.mp4"
    val expiredPath1 = "/data/user/0/com.example/files/recordings/cam1_old1.mp4"
    val expiredPath2 = "/data/user/0/com.example/files/recordings/cam2_old2.mp4"

    val filtered = StorageRetentionEngine.filterExpiredCandidates(
      candidatePaths = listOf(activePath, expiredPath1, expiredPath2),
      protectedActivePaths = setOf(activePath)
    )

    assertEquals(listOf(expiredPath1, expiredPath2), filtered)
  }

  @Test
  fun cameraStreamRecorder_adaptiveFrameInterval_reducesForegroundUiLoad() {
    // Offscreen / headless GL capture keeps full 10fps without touching Main Thread
    assertEquals(100L, CameraStreamRecorder.computeTargetFrameIntervalMs(activeRecorderCount = 1, isForegroundCapture = false))
    assertEquals(100L, CameraStreamRecorder.computeTargetFrameIntervalMs(activeRecorderCount = 4, isForegroundCapture = false))

    // Foreground UI capture scales down frame rate cleanly as simultaneous recordings increase
    assertEquals(125L, CameraStreamRecorder.computeTargetFrameIntervalMs(activeRecorderCount = 1, isForegroundCapture = true))
    assertEquals(175L, CameraStreamRecorder.computeTargetFrameIntervalMs(activeRecorderCount = 2, isForegroundCapture = true))
    assertEquals(210L, CameraStreamRecorder.computeTargetFrameIntervalMs(activeRecorderCount = 3, isForegroundCapture = true))
  }

  @Test
  fun streamManager_quantizeLatencyMs_absorbsJitterRecompositions() {
    assertEquals(0L, RtspStreamManager.quantizeLatencyMs(0L))
    assertEquals(0L, RtspStreamManager.quantizeLatencyMs(-25L))
    assertEquals(300L, RtspStreamManager.quantizeLatencyMs(312L))
    assertEquals(300L, RtspStreamManager.quantizeLatencyMs(318L))
    assertEquals(350L, RtspStreamManager.quantizeLatencyMs(340L))
  }

  @Test
  fun streamManager_transportSelectionAndHeadlessHealthEvaluation() {
    assertTrue(RtspStreamManager.resolveUseTcpTransport(RtspTransport.TCP, 3))
    assertFalse(RtspStreamManager.resolveUseTcpTransport(RtspTransport.UDP, 0))
    assertTrue(RtspStreamManager.resolveUseTcpTransport(RtspTransport.AUTO, 0))
    assertTrue(RtspStreamManager.resolveUseTcpTransport(RtspTransport.AUTO, 1))
    assertTrue(RtspStreamManager.resolveUseTcpTransport(RtspTransport.AUTO, 2))
    assertFalse(RtspStreamManager.resolveUseTcpTransport(RtspTransport.AUTO, 3))
    assertTrue(RtspStreamManager.resolveUseTcpTransport(RtspTransport.AUTO, 4))

    val headlessAlive = RtspStreamManager.evaluateLiveVideoHealth(
      isLiveRtsp = true,
      isPlaying = true,
      playbackState = Player.STATE_READY,
      hasError = false,
      hasSelectedVideoTrack = true,
      rawBufferedMs = 200L,
      currentRenderedFrames = 500,
      previousRenderedFrames = 500,
      currentPositionMs = 30_000L,
      previousPositionMs = 30_000L,
      hasAttachedSurface = false,
      headlessFrameProgressed = true
    )
    assertTrue(headlessAlive.healthyProgress)
    assertEquals(0, headlessAlive.stallIncrement)
    assertTrue(headlessAlive.isLive)
  }

  @Test
  fun recordingScheduler_classifiesZeroFrameFailuresAccurately() {
    assertEquals(
      RecordingSchedulerEngine.FailureType.LOW_STORAGE,
      RecordingSchedulerEngine.classifyZeroFrameFailure(
        freeSpaceMb = 8L,
        recorderFailureReason = null,
        recorderInitFailed = false
      )
    )
    assertEquals(
      RecordingSchedulerEngine.FailureType.ENCODER_ERROR,
      RecordingSchedulerEngine.classifyZeroFrameFailure(
        freeSpaceMb = 500L,
        recorderFailureReason = "ENCODER_ERROR",
        recorderInitFailed = false
      )
    )
    assertEquals(
      RecordingSchedulerEngine.FailureType.ENCODER_ERROR,
      RecordingSchedulerEngine.classifyZeroFrameFailure(
        freeSpaceMb = 500L,
        recorderFailureReason = null,
        recorderInitFailed = true
      )
    )
    assertEquals(
      RecordingSchedulerEngine.FailureType.STREAM_DISCONNECTED,
      RecordingSchedulerEngine.classifyZeroFrameFailure(
        freeSpaceMb = 500L,
        recorderFailureReason = "STREAM_DISCONNECTED",
        recorderInitFailed = false
      )
    )
  }

  @Test
  fun recordingScheduler_persistedManualCameraIds_parseSerializeAndFilter() {
    assertEquals(emptySet<String>(), RecordingSchedulerEngine.parsePersistedManualCameraIds(null))
    assertEquals(emptySet<String>(), RecordingSchedulerEngine.parsePersistedManualCameraIds(" ,  , "))

    val parsed = RecordingSchedulerEngine.parsePersistedManualCameraIds("cam_2, cam_1 ,,cam_2 ")
    assertEquals(setOf("cam_2", "cam_1"), parsed)
    assertEquals("cam_1,cam_2", RecordingSchedulerEngine.serializePersistedManualCameraIds(parsed))

    val cam1 = CameraEntity(id = "cam_1", name = "C230", rtspUrl = "rtsp://192.168.1.10/stream1")
    val cam2 = CameraEntity(id = "cam_2", name = "C520WS", rtspUrl = "rtsp://192.168.1.11/stream1")
    val cam3 = CameraEntity(id = "cam_3", name = "Gate", rtspUrl = "rtsp://192.168.1.12/stream1")

    val recoverable = RecordingSchedulerEngine.filterRecoverableManualCameras(
      enabledCameras = listOf(cam1, cam2, cam3),
      persistedIds = setOf("cam_1", "cam_2", "cam_deleted"),
      activeSessionIds = setOf("cam_1")
    )
    assertEquals(listOf("cam_2"), recoverable.map { it.id })
  }

  @Test
  fun streamManager_fastPathHeadlessCapture_requiresBackgroundReadyBoundPlayer() {
    assertTrue(
      RtspStreamManager.shouldUseFastPathHeadlessCapture(
        isForegroundCaptureActive = false,
        hasReadyGrabber = true,
        hasPlayer = true,
        boundMatchesPlayer = true
      )
    )
    assertFalse(
      RtspStreamManager.shouldUseFastPathHeadlessCapture(
        isForegroundCaptureActive = true,
        hasReadyGrabber = true,
        hasPlayer = true,
        boundMatchesPlayer = true
      )
    )
    assertFalse(
      RtspStreamManager.shouldUseFastPathHeadlessCapture(
        isForegroundCaptureActive = false,
        hasReadyGrabber = false,
        hasPlayer = true,
        boundMatchesPlayer = true
      )
    )
    assertFalse(
      RtspStreamManager.shouldUseFastPathHeadlessCapture(
        isForegroundCaptureActive = false,
        hasReadyGrabber = true,
        hasPlayer = false,
        boundMatchesPlayer = false
      )
    )
    assertFalse(
      RtspStreamManager.shouldUseFastPathHeadlessCapture(
        isForegroundCaptureActive = false,
        hasReadyGrabber = true,
        hasPlayer = true,
        boundMatchesPlayer = false
      )
    )
  }

  @Test
  fun cameraStreamRecorder_eosDrainTimeout_capsAtDeadline() {
    assertFalse(CameraStreamRecorder.hasEosDrainTimedOut(startMs = 1_000L, nowMs = 2_799L, maxMs = 1_800L))
    assertTrue(CameraStreamRecorder.hasEosDrainTimedOut(startMs = 1_000L, nowMs = 2_800L, maxMs = 1_800L))
    assertTrue(CameraStreamRecorder.hasEosDrainTimedOut(startMs = 1_000L, nowMs = 5_000L, maxMs = 1_800L))
  }

  @Test
  fun keepAliveService_batteryBannerVisibility_evaluatesRecordingAndDismissState() {
    assertTrue(
      SurveillanceKeepAliveService.shouldShowBatteryOptimizationBanner(
        activeRecordingCount = 2,
        isBatteryOptimizationIgnored = false,
        isDismissed = false
      )
    )
    assertFalse(
      SurveillanceKeepAliveService.shouldShowBatteryOptimizationBanner(
        activeRecordingCount = 0,
        isBatteryOptimizationIgnored = false,
        isDismissed = false
      )
    )
    assertFalse(
      SurveillanceKeepAliveService.shouldShowBatteryOptimizationBanner(
        activeRecordingCount = 2,
        isBatteryOptimizationIgnored = true,
        isDismissed = false
      )
    )
    assertFalse(
      SurveillanceKeepAliveService.shouldShowBatteryOptimizationBanner(
        activeRecordingCount = 2,
        isBatteryOptimizationIgnored = false,
        isDismissed = true
      )
    )
  }

  @Test
  fun streamManager_urlValidationAndConfigSignature_preventInvalidSecondCameraCrash() {
    assertTrue(RtspStreamManager.isValidStreamUrl("rtsp://192.168.1.50:554/stream1"))
    assertTrue(RtspStreamManager.isValidStreamUrl("RTSPS://cam.local/live"))
    assertTrue(RtspStreamManager.isValidStreamUrl("http://192.168.1.60:8080/video.mp4"))

    assertFalse(RtspStreamManager.isValidStreamUrl(""))
    assertFalse(RtspStreamManager.isValidStreamUrl("rtsp://"))
    assertFalse(RtspStreamManager.isValidStreamUrl("rtsp:///stream1"))
    assertFalse(RtspStreamManager.isValidStreamUrl("ftp://192.168.1.50/stream1"))
    assertFalse(RtspStreamManager.isValidStreamUrl("rtsp://192.168.1.50/bad space"))

    val baseCam = CameraEntity(
      id = "cam_2",
      name = "C520WS",
      rtspUrl = "rtsp://192.168.1.51:554/stream1",
      username = "admin",
      password = "secret",
      transport = RtspTransport.TCP
    )
    val sameConfig = RtspStreamManager.computeStreamConfigSignature(baseCam)
    val changedPass = RtspStreamManager.computeStreamConfigSignature(baseCam.copy(password = "newpass"))
    val changedTransport = RtspStreamManager.computeStreamConfigSignature(baseCam.copy(transport = RtspTransport.UDP))

    assertTrue(sameConfig != changedPass)
    assertTrue(sameConfig != changedTransport)
  }

  @Test
  fun streamManager_liveRtspLoadControlAndExponentialBackoff() {
    val rtspProfile = RtspStreamManager.computeLoadControlProfile(isLiveRtsp = true)
    val httpProfile = RtspStreamManager.computeLoadControlProfile(isLiveRtsp = false)

    // Live RTSP uses half the RAM buffer and shorter low-latency thresholds than progressive HTTP
    assertTrue(rtspProfile.targetBufferBytes < httpProfile.targetBufferBytes)
    assertEquals(6 * 1024 * 1024, rtspProfile.targetBufferBytes)
    assertTrue(rtspProfile.maxBufferMs < httpProfile.maxBufferMs)
    assertTrue(RtspStreamManager.RTSP_SOCKET_TIMEOUT_MS < RtspStreamManager.STARTUP_GRACE_MS)

    // Exponential backoff increases smoothly up to 30s cap
    assertEquals(4_000L, RtspStreamManager.computeReconnectCooldownMs(0, isError = false))
    assertEquals(7_000L, RtspStreamManager.computeReconnectCooldownMs(1, isError = false))
    assertEquals(12_000L, RtspStreamManager.computeReconnectCooldownMs(2, isError = false))
    assertEquals(20_000L, RtspStreamManager.computeReconnectCooldownMs(3, isError = false))
    assertEquals(30_000L, RtspStreamManager.computeReconnectCooldownMs(8, isError = false))

    assertEquals(5_000L, RtspStreamManager.computeReconnectCooldownMs(0, isError = true))
    assertEquals(10_000L, RtspStreamManager.computeReconnectCooldownMs(1, isError = true))
    assertEquals(18_000L, RtspStreamManager.computeReconnectCooldownMs(2, isError = true))
    assertEquals(30_000L, RtspStreamManager.computeReconnectCooldownMs(5, isError = true))
  }

  @Test
  fun cameraStreamRecorder_adaptiveBitrateAndSoftwareCodecFallbackDetection() {
    val bitrate640 = CameraStreamRecorder.computeAdaptiveBitrateBps(640, 368, fps = 10)
    assertTrue("Expected eco bitrate in 700-950 kbps for 640x368@10fps, was $bitrate640", bitrate640 in 700_000..950_000)

    val tinyClamped = CameraStreamRecorder.computeAdaptiveBitrateBps(160, 120, fps = 5)
    assertEquals(450_000, tinyClamped)

    val highClamped = CameraStreamRecorder.computeAdaptiveBitrateBps(1920, 1080, fps = 30)
    assertEquals(1_400_000, highClamped)

    assertTrue(CameraStreamRecorder.isSoftwareCodecName("c2.android.avc.encoder"))
    assertTrue(CameraStreamRecorder.isSoftwareCodecName("OMX.google.h264.encoder"))
    assertFalse(CameraStreamRecorder.isSoftwareCodecName("c2.qti.avc.encoder"))
    assertFalse(CameraStreamRecorder.isSoftwareCodecName("OMX.Exynos.AVC.Encoder"))
  }

  @Test
  fun remoteHubServer_ecoTelemetryDashboardHeadersAndAdaptiveFrameSizing() {
    assertEquals("NORMAL", RemoteHubServer.computeThermalStatus(34.5f))
    assertEquals("WARM", RemoteHubServer.computeThermalStatus(41.2f))
    assertEquals("HOT", RemoteHubServer.computeThermalStatus(46.0f))

    assertEquals(480, RemoteHubServer.normalizeRequestedWidth("320"))
    assertEquals(480, RemoteHubServer.normalizeRequestedWidth("480"))
    assertEquals(720, RemoteHubServer.normalizeRequestedWidth("640"))
    assertEquals(960, RemoteHubServer.normalizeRequestedWidth("1080"))
    assertEquals(960, RemoteHubServer.normalizeRequestedWidth(null))

    val signInHtml = RemoteHubServer.buildWebConsoleHtml(isAuthenticated = false, usernameHint = "eco<user>")
    assertTrue(signInHtml.contains("OmniView Remote Hub"))
    assertTrue(signInHtml.contains("Eco NVR"))
    assertTrue(signInHtml.contains("eco&lt;user&gt;"))

    val authedHtml = RemoteHubServer.buildWebConsoleHtml(isAuthenticated = true, mediaToken = "tok123")
    assertTrue(authedHtml.contains("OmniView Remote Hub"))
    assertTrue(authedHtml.contains("Motion Alerts"))
    assertTrue(authedHtml.contains("Hub Health"))
    assertTrue(authedHtml.contains("applyRotationStyle"))
    assertFalse(authedHtml.contains(".innerHTML"))

    var capturedMaxSide = -1
    val backend = object : RemoteHubBackend {
      override fun getSystemHealth() = HubSystemHealth(
        deviceName = "SparePixel5",
        batteryPercent = 82,
        isPluggedIn = true,
        freeStorageMb = 12_288L,
        batteryTempC = 36.4f,
        totalStorageMb = 32_768L,
        ramUsedPercent = 48,
        uptimeSeconds = 3_600L,
        thermalStatus = "NORMAL"
      )
      override fun getCameras() = emptyList<HubCameraSnapshot>()
      override fun getClips(cameraId: String?) = emptyList<HubClipSnapshot>()
      override fun getClipFile(clipId: String) = null
      override fun getAlerts(limit: Int) = emptyList<HubAlertSnapshot>()
      override fun captureCameraJpeg(cameraId: String) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
      override fun captureCameraJpeg(cameraId: String, maxSide: Int): ByteArray? {
        capturedMaxSide = maxSide
        return captureCameraJpeg(cameraId)
      }
      override fun performPtz(cameraId: String, action: String, pan: Float, tilt: Float, zoom: Float, presetToken: String) = true to "OK"
      override fun startRecording(cameraId: String) = true
      override fun stopRecording(cameraId: String) = true
      override fun triggerSnapshot(cameraId: String) = true
    }

    val server = RemoteHubServer(backend)
    val http = OkHttpClient()
    val basicCreds = Base64.getEncoder().encodeToString("admin:EcoHubPass#2026".toByteArray(StandardCharsets.UTF_8))
    try {
      server.startWithPassword(port = 0, username = "admin", password = "EcoHubPass#2026", iterations = 1_500)
      val port = server.listeningPort

      // Verify security headers on web console HTML
      http.newCall(
        Request.Builder()
          .url("http://127.0.0.1:$port/")
          .addHeader("Authorization", "Basic $basicCreds")
          .build()
      ).execute().use { resp ->
        assertEquals(200, resp.code)
        assertEquals("DENY", resp.header("X-Frame-Options"))
        assertEquals("no-referrer", resp.header("Referrer-Policy"))
        assertTrue(resp.header("Content-Security-Policy")?.contains("frame-ancestors 'none'") == true)
      }

      // Verify enriched eco telemetry in /api/status
      http.newCall(
        Request.Builder()
          .url("http://127.0.0.1:$port/api/status")
          .addHeader("Authorization", "Basic $basicCreds")
          .build()
      ).execute().use { resp ->
        assertEquals(200, resp.code)
        val body = resp.body!!.string()
        assertTrue(body.contains("\"batteryTempC\":36.4"))
        assertTrue(body.contains("\"thermalStatus\":\"NORMAL\""))
        assertTrue(body.contains("\"totalStorageMb\":32768"))
        assertTrue(body.contains("\"ramUsedPercent\":48"))
        assertTrue(body.contains("\"uptimeSeconds\":3600"))
      }

      // Verify adaptive ?w=480 sizing passes bucketed maxSide to backend
      http.newCall(
        Request.Builder()
          .url("http://127.0.0.1:$port/api/cameras/cam_1/frame.jpg?w=480")
          .addHeader("Authorization", "Basic $basicCreds")
          .build()
      ).execute().use { resp ->
        assertEquals(200, resp.code)
        assertEquals(480, capturedMaxSide)
      }
    } finally {
      server.release()
    }
  }
}
