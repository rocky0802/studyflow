export type LocationSource = 'MANUAL' | 'GEOLOCATION';

export interface UserLocation {
  country: string | null;
  countryCode: string | null;
  province: string | null;
  city: string;
  cityCode: string | null;
  timezone: string | null;
  source: LocationSource | null;
  locationUpdatedAt: string | null;
}

export interface LocationDraft {
  country: string | null;
  countryCode: string | null;
  province: string | null;
  city: string | null;
  cityCode: string | null;
  timezone: string | null;
  source: LocationSource | null;
  locationUpdatedAt: string | null;
}
