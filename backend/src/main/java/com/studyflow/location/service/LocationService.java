package com.studyflow.location.service;

import com.studyflow.location.dto.ManualLocationDTO;
import com.studyflow.location.dto.AmapKeyDTO;
import com.studyflow.location.vo.AmapKeyStatusVO;
import com.studyflow.location.dto.ReverseGeocodingDTO;
import com.studyflow.location.vo.LocationVO;
import java.util.Optional;
import java.util.function.Supplier;

public interface LocationService {
  AmapKeyStatusVO amapKeyStatus(long userId);
  AmapKeyStatusVO saveAmapKey(long userId, AmapKeyDTO request);
  AmapKeyStatusVO removeAmapKey(long userId);
  LocationVO reverseGeocode(long userId, ReverseGeocodingDTO request, Supplier<String> timezoneSupplier);
  LocationVO saveManual(long userId, ManualLocationDTO request);
  LocationVO saveGeolocation(long userId, ReverseGeocodingDTO request, Supplier<String> timezoneSupplier);
  Optional<LocationVO> current(long userId);
}
