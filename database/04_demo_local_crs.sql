BEGIN;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.spatial_ref_sys WHERE srid = 990001 AND srtext IS DISTINCT FROM 'PROJCS["Chengchuan_Demo_Local_Grid",GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137,298.257223563]],PRIMEM["Greenwich",0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"],PARAMETER["latitude_of_origin",30.59],PARAMETER["central_meridian",114.3],PARAMETER["scale_factor",1],PARAMETER["false_easting",50000],PARAMETER["false_northing",50000],UNIT["Meter",1]]') THEN
        RAISE EXCEPTION 'SRID 990001 is already assigned to another definition';
    END IF;
END $$;
INSERT INTO public.spatial_ref_sys(srid,auth_name,auth_srid,srtext,proj4text)
VALUES (990001,NULL,NULL,
'PROJCS["Chengchuan_Demo_Local_Grid",GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137,298.257223563]],PRIMEM["Greenwich",0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"],PARAMETER["latitude_of_origin",30.59],PARAMETER["central_meridian",114.3],PARAMETER["scale_factor",1],PARAMETER["false_easting",50000],PARAMETER["false_northing",50000],UNIT["Meter",1]]',
'+proj=tmerc +lat_0=30.59 +lon_0=114.3 +k=1 +x_0=50000 +y_0=50000 +datum=WGS84 +units=m +no_defs')
ON CONFLICT(srid) DO NOTHING;
CREATE OR REPLACE VIEW water_ref.v_monitoring_point_local_demo AS
SELECT point_id, name, zone_id, public.ST_Transform(location,990001)::public.geometry(Point,990001) AS location_local
FROM water_ref.monitoring_point;
CREATE OR REPLACE VIEW water_ref.v_pipe_segment_local_demo AS
SELECT pipe_id, zone_id, diameter_mm, material, public.ST_Transform(geometry,990001)::public.geometry(LineString,990001) AS geometry_local
FROM water_ref.pipe_segment;
CREATE OR REPLACE VIEW water_ref.v_zone_local_demo AS
SELECT zone_id, name, public.ST_Transform(boundary,990001)::public.geometry(Polygon,990001) AS boundary_local
FROM water_ref.zone;
COMMIT;
