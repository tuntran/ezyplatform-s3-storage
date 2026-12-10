mvn -pl . clean install & ^
mvn -pl s3-storage-sdk clean install & ^
mvn -pl s3-storage-admin-plugin clean install -Pexport,\!test & ^
mvn -pl s3-storage-web-plugin clean install -Pexport,\!test & ^
ezy.bat package & ^
ezy.bat export
