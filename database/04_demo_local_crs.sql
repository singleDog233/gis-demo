BEGIN;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.spatial_ref_sys WHERE srid = 990002 AND srtext IS DISTINCT FROM 'PROJCS["Ningbo_Demo_Local_Grid",GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137,298.257223563]],PRIMEM["Greenwich",0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"],PARAMETER["latitude_of_origin",29.86],PARAMETER["central_meridian",121.55],PARAMETER["scale_factor",1],PARAMETER["false_easting",50000],PARAMETER["false_northing",50000],UNIT["Meter",1]]') THEN
        RAISE EXCEPTION 'SRID 990002 is already assigned to another definition';
    END IF;
END $$;
INSERT INTO public.spatial_ref_sys(srid,auth_name,auth_srid,srtext,proj4text)
VALUES (990002,NULL,NULL,
'PROJCS["Ningbo_Demo_Local_Grid",GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137,298.257223563]],PRIMEM["Greenwich",0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"],PARAMETER["latitude_of_origin",29.86],PARAMETER["central_meridian",121.55],PARAMETER["scale_factor",1],PARAMETER["false_easting",50000],PARAMETER["false_northing",50000],UNIT["Meter",1]]',
'+proj=tmerc +lat_0=29.86 +lon_0=121.55 +k=1 +x_0=50000 +y_0=50000 +datum=WGS84 +units=m +no_defs')
ON CONFLICT(srid) DO NOTHING;
DROP VIEW IF EXISTS water_ref.v_monitoring_point_local_demo;
DROP VIEW IF EXISTS water_ref.v_pipe_segment_local_demo;
DROP VIEW IF EXISTS water_ref.v_zone_local_demo;
CREATE VIEW water_ref.v_monitoring_point_local_demo AS
SELECT point_id, name, zone_id, public.ST_Transform(location,990002)::public.geometry(Point,990002) AS location_local
FROM water_ref.monitoring_point;
CREATE VIEW water_ref.v_pipe_segment_local_demo AS
SELECT pipe_id, zone_id, diameter_mm, material, public.ST_Transform(geometry,990002)::public.geometry(LineString,990002) AS geometry_local
FROM water_ref.pipe_segment;
CREATE VIEW water_ref.v_zone_local_demo AS
SELECT zone_id, name, public.ST_Transform(boundary,990002)::public.geometry(Polygon,990002) AS boundary_local
FROM water_ref.zone;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname='water_reader') THEN
        GRANT SELECT ON water_ref.v_monitoring_point_local_demo, water_ref.v_pipe_segment_local_demo, water_ref.v_zone_local_demo TO water_reader;
    END IF;
END $$;
COMMIT;
