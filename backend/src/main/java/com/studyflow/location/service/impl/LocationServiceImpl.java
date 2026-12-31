package com.studyflow.location.service.impl;

import com.studyflow.common.ApiException;
import com.studyflow.location.client.GeocodingClient;
import com.studyflow.location.dto.ManualLocationDTO;
import com.studyflow.location.dto.AmapKeyDTO;
import com.studyflow.location.vo.AmapKeyStatusVO;
import com.studyflow.model.service.SecretCipher;
import com.studyflow.location.dto.ReverseGeocodingDTO;
import com.studyflow.location.entity.UserLocationPreference;
import com.studyflow.location.enums.LocationSource;
import com.studyflow.location.service.LocationService;
import com.studyflow.location.vo.LocationVO;
import com.studyflow.user.UserProfileService;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

@Service
public class LocationServiceImpl implements LocationService {
  private final GeocodingClient geocoding;
  private final UserProfileService profiles;
  private final SecretCipher cipher;

  public LocationServiceImpl(GeocodingClient geocoding, UserProfileService profiles, SecretCipher cipher) {
    this.geocoding = geocoding;
    this.profiles = profiles;
    this.cipher = cipher;
  }

  @Override
  public AmapKeyStatusVO amapKeyStatus(long userId) {
    return new AmapKeyStatusVO(profiles.encryptedAmapKey(userId) != null, geocoding.configured());
  }

  @Override
  public AmapKeyStatusVO saveAmapKey(long userId, AmapKeyDTO request) {
    String encrypted;
    try {
      encrypted = cipher.encrypt(request.key(), "location:amap:" + userId);
    } catch (ApiException e) {
      throw new ApiException(503, "MAP_KEY_STORAGE_ERROR", "无法加密保存高德 Key，请联系管理员检查服务端加密配置",e);
    }
    profiles.setEncryptedAmapKey(userId, encrypted);
    return new AmapKeyStatusVO(true, geocoding.configured());
  }

  @Override
  public AmapKeyStatusVO removeAmapKey(long userId) {
    profiles.setEncryptedAmapKey(userId, null);
    return new AmapKeyStatusVO(false, geocoding.configured());
  }

  private String personalKey(long userId) {
    String encrypted = profiles.encryptedAmapKey(userId);
    if (encrypted == null) return null;
    try {
      return cipher.decrypt(encrypted, "location:amap:" + userId);
    } catch (ApiException e) {
      throw new ApiException(503, "MAP_KEY_STORAGE_ERROR", "无法读取个人高德 Key，请重新保存或移除",e);
    }
  }

  @Override
  public LocationVO reverseGeocode(long userId, ReverseGeocodingDTO request, Supplier<String> timezoneSupplier) {
    String timezone = timezoneSupplier == null ? null : timezoneSupplier.get();
    if (timezone != null) {
      try {
        timezone = ZoneId.of(timezone.strip()).getId();
      } catch (DateTimeException ignored) {
        timezone = null;
      }
    }
    String key = personalKey(userId);
    LocationVO result = key == null ? geocoding.reverse(request.latitude(), request.longitude(), timezone)
        : geocoding.reverseWithAmap(request.latitude(), request.longitude(), timezone, key);
    if (result.city() == null || result.city().isBlank() || result.city().length() > 120
        || tooLong(result.country(), 120) || tooLong(result.province(), 120)
        || tooLong(result.countryCode(), 8) || tooLong(result.cityCode(), 64) || tooLong(result.timezone(), 64)) {
      throw new ApiException(502, "GEOCODING_UPSTREAM_ERROR", "逆地理编码服务异常，未获得有效城市");
    }
    return result.withSource(LocationSource.GEOLOCATION);
  }

  private static boolean tooLong(String value, int max) {
    return value != null && value.length() > max;
  }

  @Override
  public LocationVO saveManual(long userId, ManualLocationDTO request) {
    String city = request.city() == null ? "" : request.city().strip();
    if (city.isEmpty() || !city.matches("[\\p{L}\\p{M} .·'’ʼ-]+") || city.codePoints().noneMatch(Character::isLetter)) {
      throw ApiException.invalid("请仅输入城市名称，不要填写坐标或详细地址");
    }
    LocationVO manual = new LocationVO(null, null, null, city, null, null, LocationSource.MANUAL, null);
    return toView(profiles.saveLocation(userId, manual));
  }

  @Override
  public LocationVO saveGeolocation(long userId, ReverseGeocodingDTO request, Supplier<String> timezoneSupplier) {
    LocationVO resolved = reverseGeocode(userId, request, timezoneSupplier);
    return toView(profiles.saveLocation(userId, resolved));
  }

  @Override
  public Optional<LocationVO> current(long userId) {
    return Optional.ofNullable(profiles.location(userId))
        .filter(row -> row.getCity() != null && !row.getCity().isBlank()).map(LocationServiceImpl::toView);
  }

  private static LocationVO toView(UserLocationPreference row) {
    LocationSource source = row.getLocationSource() == null ? null : LocationSource.valueOf(row.getLocationSource());
    return new LocationVO(row.getCountry(), row.getCountryCode(), row.getProvince(), row.getCity(), row.getCityCode(),
        row.getTimezone(), source, row.getLocationUpdatedAt());
  }
}
